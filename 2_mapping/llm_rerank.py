#!/usr/bin/env python3
"""
Stage 3: LLM Reranking for API Mapping
"""

import argparse
import json
import sys
import time
import re
from pathlib import Path
from typing import List, Dict, Any, Tuple
from dotenv import load_dotenv
import os
from concurrent.futures import ThreadPoolExecutor
from tqdm import tqdm

from langchain_openai import ChatOpenAI
from langchain.schema import SystemMessage, HumanMessage

from main import APIIndexer, load_json_file


SYSTEM_PROMPT = """You are an expert Java developer specializing in Maven library migration. You have deep expertise in identifying and matching APIs across different Java libraries, understanding their semantic equivalence, functional similarities, and migration patterns.

Your task is to rerank a numbered list of candidate APIs from a target library to find the best matches for a query API from a source library. You will be given:
1. Query API information (name, parameters, return type, JavaDoc, library coordinates)
2. Target library information (GroupID, ArtifactID, Version)
3. A numbered list of candidate APIs (numbered starting from 1)

Your goal is to select and rank the top 10 most likely matching APIs based on:
- Functional similarity (what the API does)
- Semantic equivalence (similar purpose and behavior)
- Parameter compatibility
- Return type compatibility
- JavaDoc description similarity
- Common migration patterns between libraries

IMPORTANT OUTPUT FORMAT:
You MUST respond in TWO parts:

1. First, output your complete reasoning process inside <think></think> tags:
    - Step 1 - Original Functionality Analysis: Identify the core functionality and intent of the original API. 
    - Step 2 - Candidate Evaluation: For each candidate API, assess the following criteria: 
        - (a) Functional Alignment: Does this API provide equivalent or similar functionality? 
        - (b) Replacement Role: Does this API fully coverage the original functionality, or does it only provide partial coverage that requires combining with other APIs? 
    - Step 3 - Incremental Functionality Coverage: Prioritize a series of APIs that cover the original functionality first, rather than considering individual API functionality. Start by identifying the API most similar to the original functionality, then incrementally add complementary APIs to ensure complete functional coverage. This series of APIs should be ranked higher. 
    - Step 4 - Final Selection with Reason: Select the top candidates and provide a brief reason for each selection.

2. Then, output a valid JSON object in this exact format:
{
  "top_10": ["3|size", "15|fromJson", "2|toJson", "8|getAsString", "41|parse", "27|toString", "5|get", "19|add", "33|remove", "12|clear"]
}

IMPORTANT: Each item in the list MUST follow the format "number|api_name" where:
- number: the candidate number (starting from 1)
- api_name: the exact API Name shown for that candidate

Example output:
<think>
...
</think>
{
  "top_10": ["3|size", "15|fromJson", "2|toJson", "8|getAsString", "41|parse", "27|toString", "5|get", "19|add", "33|remove", "12|clear"]
}

Rules:
1. ALWAYS start with <think> tags containing your reasoning process
2. After </think>, output EXACTLY 10 items in JSON format (or fewer if there are fewer than 10 candidates)
3. Each item MUST be a string in the format "number|api_name"
4. The number MUST be a candidate number from the provided list (starting from 1)
5. The api_name MUST match the exact "API Name" field shown for each candidate
6. Order them by matching confidence (best match first)
7. Do NOT use numbers outside the candidate range
8. The JSON must be valid and parseable
"""


def extract_api_name(api_sign: str) -> str:
    return api_sign.split("(")[0].split(".")[-1]


def validate_llm_output(response_text: str, num_candidates: int,
                        candidates: List[Dict[str, Any]]) -> Tuple[bool, List[str], str]:
    try:
        cleaned_text = re.sub(r'<think>.*?</think>', '', response_text, flags=re.DOTALL).strip()

        try:
            response_json = json.loads(cleaned_text)
        except json.JSONDecodeError as e:
            return False, [], f"JSON parse error: {str(e)}"

        if 'top_10' not in response_json:
            return False, [], "Missing 'top_10' field"

        top_10 = response_json['top_10']

        if not isinstance(top_10, list):
            return False, [], f"'top_10' should be list, got {type(top_10).__name__}"

        if len(top_10) != 10:
            return False, [], f"'top_10' should have 10 items, got {len(top_10)}"

        for i, item in enumerate(top_10, 1):
            if not isinstance(item, str):
                return False, [], f"Item {i} should be string"

            if "|" not in item:
                return False, [], f"Item {i} '{item}' missing '|' separator"

            parts = item.split("|", 1)
            idx_str, api_name = parts[0], parts[1]

            try:
                idx = int(idx_str)
            except ValueError:
                return False, [], f"Item {i} index '{idx_str}' is not integer"

            if idx < 1 or idx > num_candidates:
                return False, [], f"Item {i} index {idx} out of range (1-{num_candidates})"

            expected_api_name = candidates[idx - 1].get('api_name', '')
            if api_name != expected_api_name:
                return False, [], f"Item {i} api_name mismatch: expected '{expected_api_name}', got '{api_name}'"

        return True, top_10, ""

    except Exception as e:
        return False, [], f"Validation error: {str(e)}"


def build_human_message(query_api: Dict[str, Any], candidates: List[Dict[str, Any]]) -> str:
    query_info = f"""Query API:
- Library: {query_api.get('GroupID', 'N/A')}:{query_api.get('ArtifactID', 'N/A')}:{query_api.get('Version', 'N/A')}
- API Signature: {query_api.get('ApiSign', 'N/A')}
- Return Type: {query_api.get('MethodReturnType', 'N/A')}
- JavaDoc: {query_api.get('JavaDoc', 'N/A')}
"""

    candidates_info = f"Candidate APIs (numbered from 1 to {len(candidates)}, ranked by initial retrieval score):\n\n"
    for i, candidate in enumerate(candidates, 1):
        candidates_info += f"[{i}]\n"
        candidates_info += f"    Library: {candidate.get('group_id', 'N/A')}:{candidate.get('artifact_id', 'N/A')}:{candidate.get('version', 'N/A')}\n"
        candidates_info += f"    API Name: {candidate.get('api_name', 'N/A')}\n"
        candidates_info += f"    API Signature: {candidate['api_sign']}\n"
        if candidate.get('return_type'):
            candidates_info += f"    Return Type: {candidate['return_type']}\n"
        if candidate.get('javadoc'):
            candidates_info += f"    JavaDoc: {candidate['javadoc']}\n"
        candidates_info += "\n"

    return f"{query_info}\n{candidates_info}Please analyze and return the top 10 best matching candidate numbers in the required JSON format."


def call_llm_with_retry(llm: ChatOpenAI, query_api: Dict[str, Any],
                        candidates: List[Dict[str, Any]],
                        max_retries: int = 5) -> Tuple[bool, List[str], int]:
    human_message = build_human_message(query_api, candidates)
    num_candidates = len(candidates)
    last_error_msg = ""

    for retry in range(max_retries):
        try:
            messages = [
                SystemMessage(content=SYSTEM_PROMPT),
                HumanMessage(content=human_message)
            ]

            if retry > 0:
                retry_prompt = f"IMPORTANT: Previous response had error: {last_error_msg}\n\n"
                retry_prompt += f"Requirements:\n"
                retry_prompt += f"1. Output reasoning in <think></think> tags\n"
                retry_prompt += f"2. Output JSON with EXACTLY 10 items\n"
                retry_prompt += f"3. Each item: \"number|api_name\" format\n"
                retry_prompt += f"4. Numbers: 1 to {num_candidates}\n"
                retry_prompt += f"5. API names must match exactly\n"
                messages.append(HumanMessage(content=retry_prompt))

            response = llm.invoke(messages)
            is_valid, top_10_items, error_msg = validate_llm_output(response.content, num_candidates, candidates)

            if is_valid:
                return True, top_10_items, retry
            else:
                last_error_msg = error_msg

        except Exception as e:
            last_error_msg = f"LLM error: {str(e)}"

    return False, [], max_retries


def process_single_llm_rerank(task: Dict[str, Any]) -> Dict[str, Any]:
    llm = ChatOpenAI(
        model=task['model_name'],
        api_key=task['api_key'],
        base_url=task['base_url'],
        temperature=0
    )

    success, llm_top_10_items, num_retries = call_llm_with_retry(
        llm, task['origin_api'], task['candidates']
    )

    if not success:
        return {
            'success': False,
            'origin_api_sign': task['origin_api'].get('ApiSign', '')
        }

    llm_top_10_signs = []
    for item in llm_top_10_items:
        idx = int(item.split("|")[0])
        llm_top_10_signs.append(task['candidate_signs'][idx - 1])

    return {
        'success': True,
        'origin_api_sign': task['origin_api'].get('ApiSign', ''),
        'llm_top_10_signs': llm_top_10_signs,
        'num_retries': num_retries
    }


def main():
    parser = argparse.ArgumentParser(description='LLM Reranking for API Mapping')
    parser.add_argument('--api-name', type=int, required=True)
    parser.add_argument('--parameter', type=int, required=True)
    parser.add_argument('--return-type', type=int, required=True)
    parser.add_argument('--javadoc', type=int, required=True)
    parser.add_argument('--bm25', type=float, required=True)
    parser.add_argument('--embedding', type=float, required=True)
    parser.add_argument('--data-dir', type=str, required=True)
    parser.add_argument('--k', type=int, default=50)
    parser.add_argument('--output', type=str, default=None)

    args = parser.parse_args()

    load_dotenv()
    api_key = os.getenv('API_KEY')
    if not api_key:
        print("Error: API_KEY not found")
        sys.exit(1)

    weights = {
        'api_name': args.api_name,
        'parameter': args.parameter,
        'return_type': args.return_type,
        'javadoc': args.javadoc,
        'bm25': args.bm25,
        'embedding': args.embedding
    }

    data_dir = Path(args.data_dir)
    k_value = args.k

    print("=" * 60)
    print("LLM Reranking")
    print("=" * 60)
    print(f"Weights: api_name={weights['api_name']}, param={weights['parameter']}, return={weights['return_type']}, javadoc={weights['javadoc']}")
    print(f"RRF: BM25={weights['bm25']}, Embedding={weights['embedding']}")
    print(f"Data dir: {data_dir}, Top-K: {k_value}")

    if not data_dir.exists():
        print(f"Error: Data dir not found: {data_dir}")
        sys.exit(1)

    manifest_file = data_dir / "manifest.json"
    if not manifest_file.exists():
        print(f"Error: Manifest not found: {manifest_file}")
        sys.exit(1)

    with open(manifest_file, 'r', encoding='utf-8') as f:
        manifest = json.load(f)

    test_cases = manifest['groups']
    print(f"Groups: {len(test_cases)}, Total pairs: {manifest['total_pairs']}")

    llm_config = {
        'model_name': os.getenv('MODEL_NAME', ''),
        'api_key': api_key,
        'base_url': os.getenv('BASE_URL', '')
    }

    indexer = APIIndexer(
        api_name_weight=weights['api_name'],
        parameter_weight=weights['parameter'],
        return_type_weight=weights['return_type'],
        javadoc_weight=weights['javadoc'],
        bm25_weight=weights['bm25'],
        embedding_weight=weights['embedding']
    )
    indexer.load_embedding_model()

    start_time = time.time()

    # Phase 1: Collect reranker results
    print("\nPhase 1: Collecting reranker results...")
    rerank_tasks = []

    for group_idx, (group_name, group_info) in enumerate(test_cases.items(), 1):
        print(f"[{group_idx}/{len(test_cases)}] {group_name} ({group_info['pair_count']} pairs)")

        origin_file = data_dir / group_info['origin_file']
        target_file = data_dir / group_info['target_file']

        origin_apis = load_json_file(str(origin_file))
        target_apis = load_json_file(str(target_file))

        if origin_apis is None or target_apis is None:
            continue

        indexer.build_indexes(target_apis)

        for origin_api in tqdm(origin_apis, leave=False):
            similar_apis = indexer.search_similar_apis(origin_api, top_k=None)
            top_k_results = similar_apis[:k_value]

            candidates = []
            candidate_signs = []

            for api, _score, rank in top_k_results:
                api_sign = api.get('ApiSign', 'Unknown')
                candidates.append({
                    'api_sign': api_sign,
                    'api_name': extract_api_name(api_sign),
                    'group_id': api.get('GroupID', 'N/A'),
                    'artifact_id': api.get('ArtifactID', 'N/A'),
                    'version': api.get('Version', 'N/A'),
                    'return_type': api.get('MethodReturnType', ''),
                    'javadoc': api.get('JavaDoc', '')
                })
                candidate_signs.append(api_sign)

            rerank_tasks.append({
                'origin_api': origin_api,
                'candidates': candidates,
                'candidate_signs': candidate_signs,
                **llm_config
            })

    print(f"\nPhase 1 complete: {len(rerank_tasks)} tasks\n")

    # Phase 2: Parallel LLM reranking
    print("Phase 2: Parallel LLM reranking...")
    results = []
    with ThreadPoolExecutor(max_workers=64) as executor:
        results = list(tqdm(
            executor.map(process_single_llm_rerank, rerank_tasks),
            total=len(rerank_tasks),
            desc="LLM Reranking"
        ))

    elapsed_time = time.time() - start_time

    # Results summary
    total_cases = len(results)
    failed_cases = sum(1 for r in results if not r['success'])
    success_cases = total_cases - failed_cases
    total_retries = sum(r.get('num_retries', 0) for r in results if r['success'])

    print(f"\n{'=' * 60}")
    print("Summary")
    print("=" * 60)
    print(f"Total: {total_cases}, Success: {success_cases}, Failed: {failed_cases}")
    if success_cases > 0:
        print(f"Avg retries: {total_retries / success_cases:.2f}")
    print(f"Time: {elapsed_time:.1f}s")

    # Save results
    result_data = {
        'weights': weights,
        'data_dir': str(data_dir),
        'k_value': k_value,
        'total_cases': total_cases,
        'success_cases': success_cases,
        'failed_cases': failed_cases,
        'results': [
            {
                'origin_api': r['origin_api_sign'],
                'llm_top_10': r.get('llm_top_10_signs', [])
            }
            for r in results if r['success']
        ]
    }

    if args.output:
        output_path = Path(args.output)
    else:
        weight_str = f"api{weights['api_name']}_param{weights['parameter']}_ret{weights['return_type']}_doc{weights['javadoc']}_bm25{weights['bm25']}_emb{weights['embedding']}"
        output_path = Path(f"llm_rerank_k{k_value}_{weight_str}.json")

    with open(output_path, 'w', encoding='utf-8') as f:
        json.dump(result_data, f, ensure_ascii=False, indent=2)

    print(f"Results saved to: {output_path}")


if __name__ == "__main__":
    main()
