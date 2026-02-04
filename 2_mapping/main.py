"""
Three-stage API Reranking: BM25+Embedding -> Reranker -> LLM
Stage 1 & 2: BM25+Embedding fusion with Reranker
"""

import json
import sys
import argparse
import re
import time
import os
from typing import List, Dict, Tuple, Any
from pathlib import Path
from abc import ABC, abstractmethod
import numpy as np
import torch
from sentence_transformers import SentenceTransformer
from rank_bm25 import BM25Okapi
import faiss

# Configuration
TOP_K = 200  # Candidates after initial retrieval
TOP_N = 50   # Final results after reranking

EMBEDDING_MODEL_NAME = "jinaai/jina-code-embeddings-0.5b"
RERANKER_TYPE = "qwen3_8b"
RERANKER_MODEL_NAME = "Qwen/Qwen3-Reranker-8B"

RRF_K = 60
BATCH_SIZE = 64

# BM25 weighting
API_NAME_WEIGHT = 4
PARAMETER_WEIGHT = 1
RETURN_TYPE_WEIGHT = 4
JAVADOC_WEIGHT = 1

# RRF fusion weights
DEFAULT_BM25_WEIGHT = 1.0
DEFAULT_EMBEDDING_WEIGHT = 2.0


class BaseReranker(ABC):
    def __init__(self, model_name: str):
        self.model_name = model_name
        self.model = None

    @abstractmethod
    def load_model(self):
        pass

    @abstractmethod
    def rerank(self, query: str, documents: List[str], top_n: int) -> List[Dict[str, Any]]:
        pass


class JinaReranker(BaseReranker):
    def load_model(self):
        if not torch.cuda.is_available():
            print("Error: Reranker requires GPU")
            sys.exit(1)

        from transformers import AutoModel
        self.model = AutoModel.from_pretrained(
            self.model_name,
            dtype="auto",
            trust_remote_code=True,
        )
        self.model.eval()
        torch.cuda.set_device(0)
        self.model = self.model.cuda()
        torch.cuda.empty_cache()

    def rerank(self, query: str, documents: List[str], top_n: int) -> List[Dict[str, Any]]:
        return self.model.rerank(query=query, documents=documents, top_n=top_n)


class Qwen3Reranker(BaseReranker):
    def load_model(self):
        if not torch.cuda.is_available():
            print("Error: Reranker requires GPU")
            sys.exit(1)

        from transformers import AutoModelForCausalLM, AutoTokenizer

        self.tokenizer = AutoTokenizer.from_pretrained(self.model_name, padding_side='left')
        self.model = AutoModelForCausalLM.from_pretrained(
            self.model_name,
            dtype=torch.float16,
            attn_implementation="flash_attention_2"
        )
        self.model = self.model.cuda()
        self.model.eval()

        self.token_false_id = self.tokenizer.convert_tokens_to_ids("no")
        self.token_true_id = self.tokenizer.convert_tokens_to_ids("yes")
        self.max_length = 1024

        prefix = "<|im_start|>system\nJudge whether the Document meets the requirements based on the Query and the Instruct provided. Note that the answer can only be \"yes\" or \"no\".<|im_end|>\n<|im_start|>user\n"
        suffix = "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n"
        self.prefix_tokens = self.tokenizer.encode(prefix, add_special_tokens=False)
        self.suffix_tokens = self.tokenizer.encode(suffix, add_special_tokens=False)

        self.instruction = "Given a query A and a passage B, A and B are both APIs in Java, and they come from two different Maven libraries that provide similar functionality. You need to determine whether the passage API is functionally similar to the query API, meaning that the passage can replace the query. You must do this by providing a prediction of either 'yes' or 'no'."

    def format_instruction(self, query: str, doc: str) -> str:
        return "<Instruct>: {instruction}\n<Query>: {query}\n<Document>: {doc}".format(
            instruction=self.instruction, query=query, doc=doc
        )

    def process_inputs(self, pairs: List[str]):
        inputs = self.tokenizer(
            pairs,
            padding=False,
            truncation='longest_first',
            return_attention_mask=False,
            max_length=self.max_length - len(self.prefix_tokens) - len(self.suffix_tokens)
        )
        for i, ele in enumerate(inputs['input_ids']):
            inputs['input_ids'][i] = self.prefix_tokens + ele + self.suffix_tokens
        inputs = self.tokenizer.pad(inputs, padding=True, return_tensors="pt")
        for key in inputs:
            inputs[key] = inputs[key].to(self.model.device)
        return inputs

    def compute_logits(self, inputs):
        batch_scores = self.model(**inputs).logits[:, -1, :]
        true_vector = batch_scores[:, self.token_true_id]
        false_vector = batch_scores[:, self.token_false_id]
        batch_scores = torch.stack([false_vector, true_vector], dim=1)
        batch_scores = torch.nn.functional.log_softmax(batch_scores, dim=1)
        return batch_scores[:, 1].exp().tolist()

    def rerank(self, query: str, documents: List[str], top_n: int) -> List[Dict[str, Any]]:
        formatted_pairs = [self.format_instruction(query, doc) for doc in documents]
        batch_size = 2
        all_scores = []

        with torch.no_grad():
            for i in range(0, len(formatted_pairs), batch_size):
                batch_pairs = formatted_pairs[i:i + batch_size]
                inputs = self.process_inputs(batch_pairs)
                batch_scores = self.compute_logits(inputs)
                all_scores.extend(batch_scores)
                del inputs, batch_scores
                torch.cuda.empty_cache()

        scored_docs = [(i, score) for i, score in enumerate(all_scores)]
        scored_docs.sort(key=lambda x: x[1], reverse=True)

        return [{'index': i, 'relevance_score': float(score)} for i, score in scored_docs[:top_n]]


def create_reranker(reranker_type: str, model_name: str) -> BaseReranker:
    if reranker_type == "jina":
        return JinaReranker(model_name)
    elif reranker_type == "qwen3_8b":
        return Qwen3Reranker(model_name)
    else:
        raise ValueError(f"Unsupported reranker type: {reranker_type}")


class APIIndexer:
    def __init__(self, api_name_weight=API_NAME_WEIGHT, parameter_weight=PARAMETER_WEIGHT,
                 return_type_weight=RETURN_TYPE_WEIGHT, javadoc_weight=JAVADOC_WEIGHT,
                 bm25_weight=DEFAULT_BM25_WEIGHT, embedding_weight=DEFAULT_EMBEDDING_WEIGHT):
        self.embedding_model = None
        self.reranker_model = None
        self.bm25_method = None
        self.method_embeddings = None
        self.faiss_index_method = None
        self.method_apis = []
        self.method_docs = []
        self.api_name_weight = api_name_weight
        self.parameter_weight = parameter_weight
        self.return_type_weight = return_type_weight
        self.javadoc_weight = javadoc_weight
        self.bm25_weight = bm25_weight
        self.embedding_weight = embedding_weight

    def load_embedding_model(self):
        print(f"Loading embedding model: {EMBEDDING_MODEL_NAME}")
        device = 'cuda' if torch.cuda.is_available() else 'cpu'

        if device == 'cuda':
            torch.cuda.init()

        self.embedding_model = SentenceTransformer(EMBEDDING_MODEL_NAME, device=device)

        if device == 'cuda':
            torch.cuda.set_device(0)
            self.embedding_model = self.embedding_model.cuda()
            torch.backends.cudnn.benchmark = True
            torch.cuda.empty_cache()

    def load_reranker_model(self):
        print(f"Loading Reranker model: {RERANKER_MODEL_NAME}")
        if not torch.cuda.is_available():
            print("Error: Reranker requires GPU")
            sys.exit(1)

        self.reranker_model = create_reranker(RERANKER_TYPE, RERANKER_MODEL_NAME)
        self.reranker_model.load_model()

    def camel_case_split(self, text: str) -> List[str]:
        words = re.sub(r'([a-z])([A-Z])', r'\1 \2', text)
        words = re.sub(r'([a-zA-Z])([0-9])', r'\1 \2', words)
        words = re.sub(r'([0-9])([a-zA-Z])', r'\1 \2', words)
        return words.split()

    def extract_method_name(self, api_sign: str) -> str:
        if '(' in api_sign:
            method_part = api_sign.split('(')[0]
            return method_part.split('.')[-1]
        return api_sign.split('.')[-1]

    def extract_declaring_type(self, api_sign: str) -> str:
        if '(' in api_sign:
            method_part = api_sign.split('(')[0]
            parts = method_part.split('.')
            if len(parts) > 1:
                return '.'.join(parts[:-1])
            return method_part
        else:
            parts = api_sign.split('.')
            if len(parts) > 1:
                return '.'.join(parts[:-1])
            return ""

    def extract_parameters(self, api_sign: str) -> str:
        if '(' not in api_sign:
            return "None"
        start = api_sign.find('(')
        end = api_sign.rfind(')')
        if start == -1 or end == -1 or end <= start:
            return "None"
        params_str = api_sign[start+1:end].strip()
        if not params_str:
            return "None"
        params = []
        for param in params_str.split(','):
            param = param.strip()
            if param:
                param_parts = param.split()
                params.append(param_parts[0] if param_parts else param)
        return ' '.join(params) if params else "None"

    def extract_class_name(self, api_sign: str) -> str:
        return api_sign.split('.')[-1]

    def generate_javadoc_from_name(self, api_sign: str, api_type: str) -> str:
        if api_type == "Method":
            name = self.extract_method_name(api_sign)
        else:
            name = self.extract_class_name(api_sign)
        return ' '.join(self.camel_case_split(name))

    def preprocess_text(self, text: str) -> str:
        text = re.sub(r'[^\w\s]', ' ', text)
        text = re.sub(r'\n+', ' ', text)
        text = re.sub(r'\s+', ' ', text)
        words = []
        for word in text.split():
            words.extend(self.camel_case_split(word))
        return ' '.join(words).lower().strip()

    def create_bm25_document(self, api: Dict[str, Any]) -> str:
        api_sign = api.get('ApiSign', '')
        javadoc = api.get('JavaDoc', '')
        api_type = api.get('ApiType', '')
        method_return_type = api.get('MethodReturnType', '')

        if not javadoc.strip():
            javadoc = self.generate_javadoc_from_name(api_sign, api_type)

        if api_type == "Method":
            api_name = self.extract_method_name(api_sign)
            parameters = self.extract_parameters(api_sign)
            return_type = method_return_type if method_return_type else "void"
        else:
            api_name = self.extract_class_name(api_sign)
            parameters = ""
            return_type = ""

        weighted_components = []
        api_name_processed = self.preprocess_text(api_name)
        weighted_components.extend([api_name_processed] * self.api_name_weight)

        if parameters and parameters != "None":
            parameters_processed = self.preprocess_text(parameters)
            weighted_components.extend([parameters_processed] * self.parameter_weight)

        if return_type and return_type != "void":
            return_type_processed = self.preprocess_text(return_type)
            weighted_components.extend([return_type_processed] * self.return_type_weight)

        javadoc_processed = self.preprocess_text(javadoc)
        weighted_components.extend([javadoc_processed] * self.javadoc_weight)
        api_sign_processed = self.preprocess_text(api_sign)
        weighted_components.append(api_sign_processed)

        return ' '.join(weighted_components)

    def create_embedding_document(self, api: Dict[str, Any], is_query: bool = False) -> str:
        api_sign = api.get('ApiSign', '')
        javadoc = api.get('JavaDoc', '')
        api_type = api.get('ApiType', '')
        method_return_type = api.get('MethodReturnType', '')

        if not javadoc.strip():
            javadoc = self.generate_javadoc_from_name(api_sign, api_type)

        prefix = "query:" if is_query else "passage:"

        if api_type == "Method":
            method_name = self.extract_method_name(api_sign)
            declaring_type = self.extract_declaring_type(api_sign)
            parameters = self.extract_parameters(api_sign)
            return_type = method_return_type if method_return_type else "void"

            processed_method_name = self.preprocess_text(method_name)
            processed_declaring_type = self.preprocess_text(declaring_type)
            processed_parameters = self.preprocess_text(parameters)
            processed_return_type = self.preprocess_text(return_type)
            processed_javadoc = self.preprocess_text(javadoc)

            return f"{prefix} Method: {processed_method_name}, Declaring type: {processed_declaring_type}, Parameters: {processed_parameters}, Return: {processed_return_type}, Document: {processed_javadoc}"
        else:
            class_name = self.extract_class_name(api_sign)
            declaring_type = self.extract_declaring_type(api_sign)

            processed_class_name = self.preprocess_text(class_name)
            processed_declaring_type = self.preprocess_text(declaring_type)
            processed_javadoc = self.preprocess_text(javadoc)

            return f"{prefix} Class: {processed_class_name}, Package: {processed_declaring_type}, Document: {processed_javadoc}"

    def create_reranker_document(self, api: Dict[str, Any]) -> str:
        api_sign = api.get('ApiSign', '')
        javadoc = api.get('JavaDoc', '')
        api_type = api.get('ApiType', '')
        method_return_type = api.get('MethodReturnType', '')

        if not javadoc.strip():
            javadoc = self.generate_javadoc_from_name(api_sign, api_type)

        method_name = self.extract_method_name(api_sign)
        parameters = self.extract_parameters(api_sign)
        return_type = method_return_type if method_return_type else "void"

        return f"Method: {method_name}, Parameters: {parameters}, Return: {return_type}, Description: {javadoc}"

    def build_indexes(self, target_apis: Dict[str, List[Dict[str, Any]]]):
        print("Building target API indexes...")

        if self.embedding_model is None:
            self.load_embedding_model()
        if self.reranker_model is None:
            self.load_reranker_model()

        self.method_apis = target_apis.get('MethodApiList', [])
        self.method_docs = [self.create_bm25_document(api) for api in self.method_apis]

        # Build BM25 index
        if self.method_docs:
            method_tokenized = [doc.split() for doc in self.method_docs]
            self.bm25_method = BM25Okapi(method_tokenized)

        # Build FAISS index
        if self.embedding_model and self.method_apis:
            method_embedding_docs = [self.create_embedding_document(api, is_query=False) for api in self.method_apis]
            embeddings_tensor = self.embedding_model.encode(
                method_embedding_docs,
                batch_size=BATCH_SIZE,
                show_progress_bar=True,
                convert_to_tensor=True,
                device='cuda' if torch.cuda.is_available() else 'cpu'
            )

            if torch.cuda.is_available() and isinstance(embeddings_tensor, torch.Tensor):
                self.method_embeddings = embeddings_tensor.cpu().numpy()
            else:
                self.method_embeddings = embeddings_tensor

            faiss.normalize_L2(self.method_embeddings)
            dimension = self.method_embeddings.shape[1]
            self.faiss_index_method = faiss.IndexFlatIP(dimension)
            self.faiss_index_method.add(self.method_embeddings)

    def rrf_fusion(self, bm25_scores: List[Tuple[int, float]],
                   embedding_scores: List[Tuple[int, float]], k: int = RRF_K) -> List[Tuple[int, float]]:
        bm25_rank_dict = {idx: i + 1 for i, (idx, _) in enumerate(bm25_scores)}
        emb_rank_dict = {idx: i + 1 for i, (idx, _) in enumerate(embedding_scores)}
        all_indices = set(bm25_rank_dict.keys()) | set(emb_rank_dict.keys())

        rrf_scores = []
        default_bm25_rank = len(bm25_scores) + 1
        default_emb_rank = len(embedding_scores) + 1

        for idx in all_indices:
            bm25_rank = bm25_rank_dict.get(idx, default_bm25_rank)
            emb_rank = emb_rank_dict.get(idx, default_emb_rank)
            rrf_score = self.bm25_weight / (k + bm25_rank) + self.embedding_weight / (k + emb_rank)
            rrf_scores.append((idx, rrf_score))

        rrf_scores.sort(key=lambda x: x[1], reverse=True)
        return rrf_scores

    def search_similar_apis(self, query_api: Dict[str, Any], top_k: int = None) -> List[Tuple[Dict[str, Any], float, int]]:
        api_type = query_api.get('ApiType', '')
        if api_type != 'Method' or not self.method_docs:
            return []

        # BM25 search
        bm25_query_doc = self.create_bm25_document(query_api)
        query_tokens = bm25_query_doc.split()
        bm25_scores = self.bm25_method.get_scores(query_tokens)
        bm25_ranked = [(i, score) for i, score in enumerate(bm25_scores)]
        bm25_ranked.sort(key=lambda x: x[1], reverse=True)

        # Embedding search
        if self.embedding_model and self.faiss_index_method:
            embedding_query_doc = self.create_embedding_document(query_api, is_query=True)
            query_embedding_tensor = self.embedding_model.encode(
                [embedding_query_doc],
                convert_to_tensor=True,
                device='cuda' if torch.cuda.is_available() else 'cpu'
            )

            if torch.cuda.is_available() and isinstance(query_embedding_tensor, torch.Tensor):
                query_embedding = query_embedding_tensor.cpu().numpy()
            else:
                query_embedding = query_embedding_tensor

            faiss.normalize_L2(query_embedding)
            k = self.faiss_index_method.ntotal
            similarities, indices = self.faiss_index_method.search(query_embedding, k)
            emb_ranked = [(int(idx), float(sim)) for idx, sim in zip(indices[0], similarities[0])]
            fused_scores = self.rrf_fusion(bm25_ranked, emb_ranked)
        else:
            fused_scores = bm25_ranked

        top_k_candidates = fused_scores[:TOP_K]

        # Reranker
        query_text = self.create_reranker_document(query_api)
        candidate_apis = [self.method_apis[idx] for idx, _ in top_k_candidates]
        document_texts = [self.create_reranker_document(api) for api in candidate_apis]

        rerank_results = self.reranker_model.rerank(
            query=query_text,
            documents=document_texts,
            top_n=TOP_N
        )

        final_results = []
        for rank, result in enumerate(rerank_results, 1):
            doc_idx = result['index']
            original_idx = top_k_candidates[doc_idx][0]
            relevance_score = result['relevance_score']
            final_results.append((self.method_apis[original_idx], relevance_score, rank))

        return final_results


def load_json_file(file_path: str) -> Any:
    try:
        with open(file_path, 'r', encoding='utf-8') as f:
            return json.load(f)
    except Exception as e:
        print(f"Error loading {file_path}: {e}")
        return None


def get_input_files() -> Tuple[str, str, dict, bool]:
    parser = argparse.ArgumentParser(description='API Mappinging Tool')
    parser.add_argument('--origin', '-o', help='Origin API list JSON file')
    parser.add_argument('--target', '-t', help='Target API list JSON file')
    parser.add_argument('--api-name-weight', type=int, default=API_NAME_WEIGHT)
    parser.add_argument('--parameter-weight', type=int, default=PARAMETER_WEIGHT)
    parser.add_argument('--return-type-weight', type=int, default=RETURN_TYPE_WEIGHT)
    parser.add_argument('--javadoc-weight', type=int, default=JAVADOC_WEIGHT)
    parser.add_argument('--bm25-weight', type=float, default=DEFAULT_BM25_WEIGHT)
    parser.add_argument('--embedding-weight', type=float, default=DEFAULT_EMBEDDING_WEIGHT)
    parser.add_argument('--verbose', '-v', action='store_true')

    args = parser.parse_args()

    origin_file = args.origin or "example_origin_api_list.json"
    target_file = args.target or "example_target_api_list.json"

    weights = {
        'api_name_weight': args.api_name_weight,
        'parameter_weight': args.parameter_weight,
        'return_type_weight': args.return_type_weight,
        'javadoc_weight': args.javadoc_weight,
        'bm25_weight': args.bm25_weight,
        'embedding_weight': args.embedding_weight
    }

    return origin_file, target_file, weights, args.verbose


def main():
    origin_file, target_file, weights, verbose = get_input_files()

    print(f"BM25 weights: api_name={weights['api_name_weight']}, param={weights['parameter_weight']}, return={weights['return_type_weight']}, javadoc={weights['javadoc_weight']}")
    print(f"RRF weights: BM25={weights['bm25_weight']}, Embedding={weights['embedding_weight']}")

    origin_apis = load_json_file(origin_file)
    target_apis = load_json_file(target_file)

    if origin_apis is None or target_apis is None:
        return

    if not isinstance(origin_apis, list):
        print("Error: Origin API list should be a list")
        return

    if not isinstance(target_apis, dict) or 'MethodApiList' not in target_apis:
        print("Error: Target API list should contain MethodApiList field")
        return

    indexer = APIIndexer(**weights)
    indexer.build_indexes(target_apis)

    print(f"\nProcessing {len(origin_apis)} origin APIs...")
    results = []

    for i, origin_api in enumerate(origin_apis):
        similar_apis = indexer.search_similar_apis(origin_api, top_k=None)
        result = {
            'origin_api': origin_api,
            'matches': [{'target_api': api, 'score': score, 'rank': rank} for api, score, rank in similar_apis]
        }
        results.append(result)

    if verbose:
        for i, result in enumerate(results):
            origin_api = result['origin_api']
            matches = result['matches']
            print(f"\n[{i+1}] Origin: {origin_api.get('ApiSign', 'Unknown')}")
            for match in matches[:10]:
                print(f"  {match['rank']}. [{match['score']:.4f}] {match['target_api'].get('ApiSign', 'Unknown')}")
    else:
        for i, result in enumerate(results):
            origin_api = result['origin_api']
            print(f"[{i+1}] {origin_api.get('ApiSign', 'Unknown')}")
            for match in result['matches']:
                print(f"  {match['rank']}|{match['score']:.6f}|{match['target_api'].get('ApiSign', 'Unknown')}")


if __name__ == "__main__":
    main()
