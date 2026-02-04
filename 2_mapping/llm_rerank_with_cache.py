#!/usr/bin/env python3
"""
LLM Reranking with Caching for Projects
"""

import argparse
import json
import sys
import time
import logging
from pathlib import Path
from typing import List, Dict, Any, Tuple, Optional
from dotenv import load_dotenv
import os
from concurrent.futures import ThreadPoolExecutor
from tqdm import tqdm
from collections import defaultdict

from langchain_openai import ChatOpenAI

from main import APIIndexer

try:
    from llm_rerank import (
        extract_api_name,
        validate_llm_output,
        build_human_message,
        call_llm_with_retry
    )
except ImportError:
    pass

logging.basicConfig(
    level=logging.INFO,
    format='%(asctime)s - %(levelname)s - %(message)s',
    handlers=[logging.StreamHandler(sys.stdout)]
)
logger = logging.getLogger(__name__)


class LLMCache:
    def __init__(self, cache_file: Path):
        self.cache_file = cache_file
        self.cache: Dict[str, List[Dict[str, Any]]] = {}
        self.load_cache()

    def load_cache(self):
        if not self.cache_file.exists():
            return
        try:
            with open(self.cache_file, 'r', encoding='utf-8') as f:
                for line in f:
                    line = line.strip()
                    if not line:
                        continue
                    try:
                        entry = json.loads(line)
                        full_api_sign = entry.get('full_api_sign')
                        mapping_apis = entry.get('mapping_apis')
                        if full_api_sign and mapping_apis:
                            self.cache[full_api_sign] = mapping_apis
                    except json.JSONDecodeError:
                        pass
            logger.info(f"Loaded {len(self.cache)} cached records")
        except Exception as e:
            logger.error(f"Cache load failed: {e}")

    def get(self, full_api_sign: str) -> Optional[List[Dict[str, Any]]]:
        return self.cache.get(full_api_sign)

    def set(self, full_api_sign: str, mapping_apis: List[Dict[str, Any]]):
        self.cache[full_api_sign] = mapping_apis
        try:
            with open(self.cache_file, 'a', encoding='utf-8') as f:
                entry = {'full_api_sign': full_api_sign, 'mapping_apis': mapping_apis}
                f.write(json.dumps(entry, ensure_ascii=False) + '\n')
        except Exception as e:
            logger.error(f"Cache write failed: {e}")

    def get_stats(self) -> Dict[str, int]:
        return {'total_cached': len(self.cache)}


def load_project_data(project_dir: Path) -> Tuple[Optional[Dict], Optional[List[Dict]], str]:
    project_name = project_dir.name
    cache_dir = project_dir / "__cache"

    if not cache_dir.exists():
        return None, None, project_name

    api_call_site_file = cache_dir / "api_call_site_only_method.json"
    migrated_api_file = cache_dir / "migrated_api_list_only_method.json"

    if not api_call_site_file.exists() or not migrated_api_file.exists():
        return None, None, project_name

    try:
        with open(api_call_site_file, 'r', encoding='utf-8') as f:
            api_call_site_data = json.load(f)
        with open(migrated_api_file, 'r', encoding='utf-8') as f:
            migrated_api_list = json.load(f)
        return api_call_site_data, migrated_api_list, project_name
    except Exception as e:
        logger.error(f"Load project {project_name} failed: {e}")
        return None, None, project_name


def extract_query_apis(api_call_site_data: Dict[str, List[Dict]]) -> List[Tuple[str, tuple, str, Dict[str, Any]]]:
    query_apis = []
    for file_path, api_list in api_call_site_data.items():
        for api_entry in api_list:
            api_info_input = api_entry.get('api_info_input')
            line_number = api_entry.get('line_number', -1)
            if isinstance(line_number, int):
                line_number = [line_number]
            line_number_tuple = tuple(line_number)
            if api_info_input:
                full_api_sign = api_info_input.get('FullApiSign', '')
                query_apis.append((file_path, line_number_tuple, full_api_sign, api_info_input))
    return query_apis


def load_existing_mappings(project_dir: Path, field_name: str = 'mapping_apis') -> Optional[Dict[Tuple[str, tuple, str], Any]]:
    cache_dir = project_dir / "__cache"
    mapping_file = cache_dir / "api_call_site_only_method_with_mapping.json"

    if not mapping_file.exists():
        return None

    try:
        with open(mapping_file, 'r', encoding='utf-8') as f:
            data = json.load(f)

        if not data:
            return None

        existing_mappings = {}
        for file_path, api_list in data.items():
            for api_entry in api_list:
                line_number = api_entry.get('line_number', -1)
                field_value = api_entry.get(field_name)
                api_info_input = api_entry.get('api_info_input', {})
                full_api_sign = api_info_input.get('FullApiSign', '')

                if isinstance(line_number, int):
                    line_number = [line_number]
                line_number_tuple = tuple(line_number)

                if field_value and full_api_sign:
                    existing_mappings[(file_path, line_number_tuple, full_api_sign)] = field_value

        return existing_mappings if existing_mappings else None

    except Exception:
        return None


def find_api_by_full_sign(migrated_api_list: List[Dict], full_api_sign: str) -> Optional[Dict]:
    for api in migrated_api_list:
        if api.get('FullApiSign') == full_api_sign:
            return api
    return None


def process_single_llm_rerank_for_cache(task: Dict[str, Any]) -> Dict[str, Any]:
    llm = ChatOpenAI(
        model=task['model_name'],
        api_key=task['api_key'],
        base_url=task['base_url'],
        temperature=0
    )

    success, llm_top_10_items, num_retries = call_llm_with_retry(
        llm, task['query_api'], task['candidates']
    )

    if not success:
        return {
            'success': False,
            'project_name': task['project_name'],
            'file_path': task['file_path'],
            'line_number': task['line_number'],
            'full_api_sign': task['full_api_sign']
        }

    top_10_api_details = []
    for item in llm_top_10_items:
        idx = int(item.split("|")[0])
        api_sign = task['candidate_signs'][idx - 1]

        for candidate in task['candidates']:
            if candidate['api_sign'] == api_sign:
                api_obj = {
                    'ApiSign': candidate['api_sign'],
                    'GroupID': candidate['group_id'],
                    'ArtifactID': candidate['artifact_id'],
                    'Version': candidate['version']
                }
                if candidate.get('return_type'):
                    api_obj['MethodReturnType'] = candidate['return_type']
                if candidate.get('javadoc'):
                    api_obj['JavaDoc'] = candidate['javadoc']
                top_10_api_details.append(api_obj)
                break

    return {
        'success': True,
        'project_name': task['project_name'],
        'file_path': task['file_path'],
        'line_number': task['line_number'],
        'full_api_sign': task['full_api_sign'],
        'mapping_apis': top_10_api_details,
        'num_retries': num_retries
    }


def save_project_result(project_dir: Path, api_call_site_data: Dict[str, List[Dict]],
                        mapping_results: Dict[Tuple[str, tuple, str], Any],
                        field_name: str = 'mapping_apis'):
    output_data = {}

    for file_path, api_list in api_call_site_data.items():
        output_data[file_path] = []
        for api_entry in api_list:
            line_number = api_entry.get('line_number', -1)
            api_info_input = api_entry.get('api_info_input', {})
            full_api_sign = api_info_input.get('FullApiSign', '')

            if isinstance(line_number, int):
                line_number = [line_number]
            line_number_tuple = tuple(line_number)
            key = (file_path, line_number_tuple, full_api_sign)

            new_entry = api_entry.copy()
            if key in mapping_results:
                new_entry[field_name] = mapping_results[key]
            elif field_name not in new_entry:
                new_entry[field_name] = []

            output_data[file_path].append(new_entry)

    output_file = project_dir / "__cache" / "api_call_site_only_method_with_mapping.json"
    try:
        with open(output_file, 'w', encoding='utf-8') as f:
            json.dump(output_data, f, ensure_ascii=False, indent=2)
        logger.info(f"Saved to: {output_file}")
    except Exception as e:
        logger.error(f"Save failed: {e}")


def main():
    parser = argparse.ArgumentParser(description='LLM Reranking with Cache')

    parser.add_argument('--mode', type=str, choices=['generate_raw', 'llm_rerank'], required=True)
    parser.add_argument('--api-name', type=int, default=1)
    parser.add_argument('--parameter', type=int, default=1)
    parser.add_argument('--return-type', type=int, default=3)
    parser.add_argument('--javadoc', type=int, default=1)
    parser.add_argument('--bm25', type=float, default=1.0)
    parser.add_argument('--embedding', type=float, default=2.0)
    parser.add_argument('--groundtruth-dir', type=str, default='groundtruth')
    parser.add_argument('--k', type=int, default=50)
    parser.add_argument('--cache-file', type=str, default='llm_rerank_cache.jsonl')
    parser.add_argument('--max-retries', type=int, default=5)

    args = parser.parse_args()

    load_dotenv()
    api_key = os.getenv('API_KEY')
    if not api_key:
        logger.error("Error: API_KEY not found")
        sys.exit(1)

    mode = args.mode
    weights = {
        'api_name': args.api_name,
        'parameter': args.parameter,
        'return_type': args.return_type,
        'javadoc': args.javadoc,
        'bm25': args.bm25,
        'embedding': args.embedding
    }

    groundtruth_dir = Path(args.groundtruth_dir)
    k_value = args.k
    cache_file = Path(args.cache_file)
    max_retries = args.max_retries

    print("=" * 60)
    print(f"LLM Reranking (Cache) - {mode.upper()} mode")
    print("=" * 60)
    print(f"Weights: api_name={weights['api_name']}, param={weights['parameter']}, return={weights['return_type']}, javadoc={weights['javadoc']}")
    print(f"RRF: BM25={weights['bm25']}, Embedding={weights['embedding']}")
    print(f"Data dir: {groundtruth_dir}, Top-K: {k_value}")

    if not groundtruth_dir.exists():
        logger.error(f"Error: Dir not found: {groundtruth_dir}")
        sys.exit(1)

    cache = LLMCache(cache_file)
    print(f"Cache: {cache.get_stats()['total_cached']} records")

    project_dirs = sorted([d for d in groundtruth_dir.iterdir() if d.is_dir()])
    print(f"Projects: {len(project_dirs)}")

    indexer = APIIndexer(
        api_name_weight=weights['api_name'],
        parameter_weight=weights['parameter'],
        return_type_weight=weights['return_type'],
        javadoc_weight=weights['javadoc'],
        bm25_weight=weights['bm25'],
        embedding_weight=weights['embedding']
    )
    indexer.load_embedding_model()

    # Stats
    total_projects = len(project_dirs)
    processed_projects = 0
    skipped_projects = 0
    total_query_apis = 0
    cache_hits = 0
    reused_mappings = 0
    llm_calls = 0
    total_retries = 0
    failed_apis = 0
    skipped_insufficient_target = 0

    start_time = time.time()

    if mode == 'generate_raw':
        print("\nGENERATE_RAW mode: Generate reranker top-50 results")

        for project_idx, project_dir in enumerate(project_dirs, 1):
            print(f"\n[{project_idx}/{total_projects}] {project_dir.name}")

            api_call_site_data, migrated_api_list, project_name = load_project_data(project_dir)
            if api_call_site_data is None or migrated_api_list is None:
                skipped_projects += 1
                continue

            query_apis = extract_query_apis(api_call_site_data)
            total_query_apis += len(query_apis)

            existing_raw_mappings = load_existing_mappings(project_dir, field_name='raw_topk_mapping_apis')
            raw_mapping_results = {}

            if len(migrated_api_list) <= 10:
                skipped_insufficient_target += 1
                for file_path, line_number, full_api_sign, _ in query_apis:
                    raw_mapping_results[(file_path, line_number, full_api_sign)] = "less_than_10"
                save_project_result(project_dir, api_call_site_data, raw_mapping_results, field_name='raw_topk_mapping_apis')
                processed_projects += 1
                continue

            target_apis_dict = {'MethodApiList': migrated_api_list, 'ClassApiList': []}
            need_prefilter = len(migrated_api_list) > k_value

            if need_prefilter:
                indexer.build_indexes(target_apis_dict)

            for file_path, line_number, full_api_sign, query_api in query_apis:
                key = (file_path, line_number, full_api_sign)

                if existing_raw_mappings and key in existing_raw_mappings:
                    raw_mapping_results[key] = existing_raw_mappings[key]
                    reused_mappings += 1
                    continue

                if need_prefilter:
                    similar_apis = indexer.search_similar_apis(query_api, top_k=None)
                    raw_topk_signs = [api.get('FullApiSign') for api, _, _ in similar_apis[:k_value]]
                else:
                    raw_topk_signs = [api.get('FullApiSign') for api in migrated_api_list]

                raw_mapping_results[key] = raw_topk_signs

            save_project_result(project_dir, api_call_site_data, raw_mapping_results, field_name='raw_topk_mapping_apis')
            processed_projects += 1

    elif mode == 'llm_rerank':
        print("\nLLM_RERANK mode: Parallel LLM reranking")

        # Phase 1: Collect tasks
        print("\nPhase 1: Collecting tasks...")
        llm_rerank_tasks = []
        project_task_mapping = defaultdict(list)

        for project_idx, project_dir in enumerate(project_dirs, 1):
            api_call_site_data, migrated_api_list, project_name = load_project_data(project_dir)
            if api_call_site_data is None or migrated_api_list is None:
                skipped_projects += 1
                continue

            query_apis = extract_query_apis(api_call_site_data)
            total_query_apis += len(query_apis)

            existing_raw_mappings = load_existing_mappings(project_dir, field_name='raw_topk_mapping_apis')
            if not existing_raw_mappings:
                skipped_projects += 1
                continue

            existing_mappings = load_existing_mappings(project_dir, field_name='mapping_apis')

            for file_path, line_number, full_api_sign, query_api in query_apis:
                key = (file_path, line_number, full_api_sign)

                if key not in existing_raw_mappings:
                    continue

                raw_topk = existing_raw_mappings[key]
                if raw_topk == "less_than_10":
                    skipped_insufficient_target += 1
                    continue

                if existing_mappings and key in existing_mappings:
                    existing_mapping = existing_mappings[key]
                    if existing_mapping and existing_mapping != "less_than_10":
                        reused_mappings += 1
                        continue

                cached_result = cache.get(full_api_sign)
                if cached_result is not None:
                    cache_hits += 1
                    continue

                candidates = []
                candidate_signs = []
                for sign in raw_topk:
                    api_obj = find_api_by_full_sign(migrated_api_list, sign)
                    if api_obj:
                        candidate = {
                            'api_sign': sign,
                            'api_name': extract_api_name(sign),
                            'group_id': api_obj.get('GroupID', ''),
                            'artifact_id': api_obj.get('ArtifactID', ''),
                            'version': api_obj.get('Version', '')
                        }
                        if api_obj.get('MethodReturnType'):
                            candidate['return_type'] = api_obj['MethodReturnType']
                        if api_obj.get('JavaDoc'):
                            candidate['javadoc'] = api_obj['JavaDoc']
                        candidates.append(candidate)
                        candidate_signs.append(sign)

                if len(candidates) < 10:
                    failed_apis += 1
                    continue

                task_idx = len(llm_rerank_tasks)
                task = {
                    'task_idx': task_idx,
                    'project_dir': project_dir,
                    'project_name': project_name,
                    'file_path': file_path,
                    'line_number': line_number,
                    'query_api': query_api,
                    'candidates': candidates,
                    'candidate_signs': candidate_signs,
                    'full_api_sign': full_api_sign,
                    'model_name': os.getenv('MODEL_NAME', ''),
                    'api_key': api_key,
                    'base_url': os.getenv('BASE_URL', ''),
                    'max_retries': max_retries
                }
                llm_rerank_tasks.append(task)
                project_task_mapping[project_dir].append(task_idx)

        print(f"Collected {len(llm_rerank_tasks)} tasks")

        # Phase 2: Parallel LLM reranking
        if llm_rerank_tasks:
            print("\nPhase 2: Parallel LLM reranking...")

            with ThreadPoolExecutor(max_workers=64) as executor:
                results = list(tqdm(
                    executor.map(process_single_llm_rerank_for_cache, llm_rerank_tasks),
                    total=len(llm_rerank_tasks),
                    desc="LLM Reranking"
                ))

            for result in results:
                if result['success']:
                    cache.set(result['full_api_sign'], result['mapping_apis'])
                    llm_calls += 1
                    total_retries += result['num_retries']
                else:
                    failed_apis += 1
                    llm_calls += 1

            # Save results per project
            for project_dir, task_indices in project_task_mapping.items():
                api_call_site_data, _, _ = load_project_data(project_dir)
                if api_call_site_data is None:
                    continue

                mapping_results = {}
                existing_mappings = load_existing_mappings(project_dir, field_name='mapping_apis')
                if existing_mappings:
                    mapping_results.update(existing_mappings)

                for task_idx in task_indices:
                    result = results[task_idx]
                    task = llm_rerank_tasks[task_idx]
                    key = (task['file_path'], task['line_number'], task['full_api_sign'])
                    mapping_results[key] = result['mapping_apis'] if result['success'] else []

                existing_raw_mappings = load_existing_mappings(project_dir, field_name='raw_topk_mapping_apis')
                if existing_raw_mappings:
                    for file_path, line_number, full_api_sign, _ in extract_query_apis(api_call_site_data):
                        key = (file_path, line_number, full_api_sign)
                        if key in existing_raw_mappings and existing_raw_mappings[key] == "less_than_10":
                            mapping_results[key] = "less_than_10"

                save_project_result(project_dir, api_call_site_data, mapping_results, field_name='mapping_apis')
                processed_projects += 1

    elapsed_time = time.time() - start_time

    # Summary
    print(f"\n{'=' * 60}")
    print("Summary")
    print("=" * 60)
    print(f"Projects: total={total_projects}, processed={processed_projects}, skipped={skipped_projects}")
    print(f"APIs: total={total_query_apis}")
    print(f"Cache hits: {cache_hits}, Reused: {reused_mappings}, LLM calls: {llm_calls}, Failed: {failed_apis}")
    if llm_calls > 0:
        print(f"Avg retries: {total_retries / llm_calls:.2f}")
    print(f"Time: {elapsed_time:.1f}s ({elapsed_time / 60:.1f}min)")
    print(f"Cache file: {cache_file}")


if __name__ == "__main__":
    main()
