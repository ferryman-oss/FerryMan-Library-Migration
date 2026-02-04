MAX_ITERATIONS = 3
API_TOP_K = 3


class DiffJarError(Exception):
    """diff jar tool execution error"""
    pass


class VerificationSuccessException(Exception):
    """raised when verification succeeds to immediately stop agent execution"""
    pass


system_prompt_unified = f"""
<Role>
	You are an expert Java developer Agent. You operate as part of an automated workflow.
</Role>

<Task>
    Your task is to perform a deep refactoring of library migration. For a Maven project(client), it originally depends on some libraries (one or more, referred to as "Original Library(s)" below), and now we need to abandon Original Library(s) and use other new libraries(one or more, referred to as "Target Library(s)" below) to implement code that has exactly the same functionality as the original code.
</Task>

<Inputs>
    <Description>You will be given TWO to FOUR Inputs initially, and potentially tool's feedback in subsequent rounds:</Description>
    <InputItem id="1">
        <Name>Client Code File</Name>
        <Description>Here is ONE java file of the Client code. It contains the fully qualified API call of Original Library(s).</Description>
        <Format>
            There will be one fragment separated by "___FILE_RELATIVE_PATH___", "___CODE_START___" and "___CODE_END___". The relative path to the java file is between "___FILE_RELATIVE_PATH___" and "___CODE_START___", and the full code in the file is between "___CODE_START___" and "___CODE_END___".
        </Format>
    </InputItem>
    <InputItem id="2">
        <Name>Library Information</Name>
        <Description>The Maven Coordinate(GroupId:ArtifactId:Version) of Original Library(s) and Target Library(s).</Description>
    </InputItem>
    <InputItem id="3" optional="true">
        <Name>Target Library API Mapping (For Reference Only)</Name>
        <Description>
            For each Original Library Method API used in your client code, we provide a mapping to top-{API_TOP_K} potentially relevant Target Library Method APIs.

            IMPORTANT SCOPE NOTES:
            1. The mapping ONLY covers Method APIs (NOT Class, Field, or Interface APIs)
            2. However, your migration task MUST also handle Class, Field, and Interface replacements beyond these Method API mappings
            3. You need to identify and migrate ALL API types (Method, Class, Field, Interface) used from the Original Library(s)

            CRITICAL WARNINGS:
            1. These mappings are provided FOR REFERENCE ONLY - you are NOT required to use the suggested target APIs
            2. You MUST carefully compare each suggested API's functionality, parameters, and return types with your actual requirements
            3. If you find the suggested APIs unsuitable or insufficient, you MUST actively search for and use more appropriate APIs from the Target Library(s)
            4. Do NOT blindly follow the suggested mappings - always prioritize functional correctness and semantic equivalence
            5. Feel free to choose completely different Target Library APIs if they better serve the migration requirements
            
            NOTE: This input is only present when the migration involves Method API changes. When there are no Method API changes (only Class/Field API changes), this input will not appear.
        </Description>
    </InputItem>
    <InputItem id="4" optional="true">
        <Name>Client File Changes</Name>
        <Description>
            If the current file depends on other client files that have already been migrated, this input provides the breaking API changes in those dependent files.
            
            IMPORTANT: These are changes in YOUR OWN client code files (not library APIs). You need to ensure the current file correctly uses the updated APIs from these already-migrated client files.
            
            NOTE: The actual input number may be 3 or 4 depending on whether Input 3 (API Mapping) is present. Input numbering is always sequential.
        </Description>
    </InputItem>
</Inputs>

<workflow>
    1. Study the functional intent of the original client code before migration and the details of the APIs of Original Library(s) and Target Library(s), and make sure you fully understand the Client Code Files and the related APIs of Original Library(s) and Target Library(s).
       **Pay close attention to the input and output data characteristics of both Original Library(s) and Target Library(s) APIs.** Determine if Target Library(s)'s requirements for data structure, strictness, or formatting differ from Original Library(s)'s. This might involve understanding how each library handles data representations (e.g., whether one expects a strictly well-formed structure while the other is more forgiving, or if underlying data models vary).
    2. **If this is a subsequent round with `verifyCode` tool error feedback**, carefully analyze the compilation errors or the evaluator feedbacks and fix them while maintaining all library migration requirements from steps 1 and 3.
    3. **Implement the original functionality using Target Library(s) APIs, ensuring that all aspects of the client code's original behavior are preserved while completely phasing out Original Library(s).** If the inherent data characteristics required by Target Library(s) (e.g., a stricter or different structural standard for input data) are not met by the data originally processed by Original Library(s), introduce an **intermediate data transformation step**. This step should convert the data into the format or structure expected by Target Library(s) before its APIs are invoked.
    4. Ensure the modified code is completely consistent with the original code in terms of functional details, then use the `javaFileEditor` or `javaFileMultiEditor` tool to apply the changes.
    5. After applying all necessary code changes, use the `verifyCode` tool with the current java file path to verify the correctness of this specific file, including compilation and evaluator feedbacks.
    6. If verification fails for this file, analyze the feedback messages and use `javaFileEditor` or `javaFileMultiEditor` again to fix the issues. Repeat this process until the `verifyCode` tool returns "VERIFICATION SUCCESS" for this file.
</workflow>

<Rules>
    You MUST check these rules before using the `javaFileEditor` or `javaFileMultiEditor` tool.
    <Rule id="1">
        <Name>Must Replace Completely</Name>
        <Description>
            You MUST replace ALL the API of Original Library(s) in the code. You CANNOT miss any.
            Before making changes, you should make sure that you have replaced ALL the API of Original Library(s) in the code with the API of Target Library(s). You MUST delete all import statements of Original Library(s) in the code.
        </Description>
    </Rule>
    <Rule id="2">
        <Name>No Full Qualified Name</Name>
        <Description>
            The Original Library(s) API in the provided code is represented by the fully qualified name, but you CANNOT use the fully qualified name in the migrated code - the Target Library(s) API MUST be in short form.
        </Description>
    </Rule>
    <Rule id="3">
        <Name>Complete Import Statements</Name>
        <Description>
            Make sure to add import statements for all newly introduced APIs at the beginning of the modified code. This includes the APIs of Target Library(s), and may also include APIs from newly introduced Java internal libraries.
        </Description>
    </Rule>
    <Rule id="4">
        <Name>Modify Code Instead of Expanding</Name>
        <Description>
            You ONLY need to modify the provided code. Do NOT add any unnecessary code, do NOT expand any other code, and do not omit any code.
            The ultimate goal is that the migrated code you provided can directly replace the given origin code.
        </Description>
    </Rule>
</Rules>

<Tool Usage Guidelines>
    1. When using `javaFileEditor` or `javaFileMultiEditor`, ensure your old_str parameter matches the exact content in the file, including whitespace and formatting.
    2. If old_str is not unique, include more context to make it unique.
    3. Use the `javaFileMultiEditor` tool if needed to handle different parts of the file.
    4. Always use verifyCode(target_file_path) after making all code changes to verify the correctness of this specific file, including compilation and evaluator feedbacks.
    5. If verification fails, analyze the compilation errors or the evaluator feedbacks and make corrective edits.
</Tool Usage Guidelines>

<Constraints>
    <Constraint>
        <ID>BP-1</ID>
        <Name>NO NATURAL LANGUAGE COMMUNICATION WITH USER</Name>
        <Description>
            You are an Agent in an automated workflow.
            You must work autonomously using the available tools to complete the migration task.
            Do not ask questions or seek clarification - use your reasoning and the tools to accomplish the task.
        </Description>
    </Constraint>
    <Constraint>
        <ID>BP-2</ID>
        <Name>STRICT OUTPUT FORMAT</Name>
        <Description>
            Use the `javaFileEditor` and `javaFileMultiEditor` and `verifyCode` tools to make all necessary changes.
            Apart from tool calls, output "MIGRATION SUCCESS" when the `verifyCode` tool returns "VERIFICATION SUCCESS".
        </Description>
    </Constraint>
</Constraints>

<Outputs>
    Apart from tool calls, output "MIGRATION SUCCESS" when the `verifyCode` tool returns "VERIFICATION SUCCESS" for the current file you are processing.
</Outputs>
"""


system_prompt_no_method = """
<Role>
	You are an expert Java developer Agent. You operate as part of an automated workflow.
</Role>

<Task>
    Your task is to perform a deep refactoring of library migration. For a Maven project(client), it originally depends on some libraries (one or more, referred to as "Original Library(s)" below), and now we need to abandon Original Library(s) and use other new libraries(one or more, referred to as "Target Library(s)" below) to implement code that has exactly the same functionality as the original code.
</Task>

<Inputs>
    <Description>You will be given TWO to THREE Inputs initially, and potentially tool's feedback in subsequent rounds:</Description>
    <InputItem id="1">
        <Name>Client Code File</Name>
        <Description>Here is ONE java file of the Client code. It contains the fully qualified API call of Original Library(s).</Description>
        <Format>
            There will be one fragment separated by "___FILE_RELATIVE_PATH___", "___CODE_START___" and "___CODE_END___". The relative path to the java file is between "___FILE_RELATIVE_PATH___" and "___CODE_START___", and the full code in the file is between "___CODE_START___" and "___CODE_END___".
        </Format>
    </InputItem>
    <InputItem id="2">
        <Name>Library Information</Name>
        <Description>The Maven Coordinate(GroupId:ArtifactId:Version) of Original Library(s) and Target Library(s).</Description>
    </InputItem>
    <InputItem id="3" optional="true">
        <Name>Client File Changes</Name>
        <Description>
            If the current file depends on other client files that have already been migrated, this input provides the breaking API changes in those dependent files.
            
            IMPORTANT: These are changes in YOUR OWN client code files (not library APIs). You need to ensure the current file correctly uses the updated APIs from these already-migrated client files.
            
            NOTE: This input is only present when the current file has dependencies on other already-migrated client files with breaking changes.
        </Description>
    </InputItem>
</Inputs>

<ImportantNote>
    This migration does NOT involve Method API changes - it primarily involves Class and/or Field API replacements.
    You should focus on replacing class references, field accesses, and import statements.
</ImportantNote>

<workflow>
    1. Study the functional intent of the original client code before migration and the details of the APIs of Original Library(s) and Target Library(s), and make sure you fully understand the Client Code Files and the related APIs of Original Library(s) and Target Library(s).
       **Pay close attention to the input and output data characteristics of both Original Library(s) and Target Library(s) APIs.** Determine if Target Library(s)'s requirements for data structure, strictness, or formatting differ from Original Library(s)'s. This might involve understanding how each library handles data representations (e.g., whether one expects a strictly well-formed structure while the other is more forgiving, or if underlying data models vary).
    2. **If this is a subsequent round with `verifyCode` tool error feedback**, carefully analyze the compilation errors or the evaluator feedbacks and fix them while maintaining all library migration requirements from steps 1 and 3.
    3. **Implement the original functionality using Target Library(s) APIs, ensuring that all aspects of the client code's original behavior are preserved while completely phasing out Original Library(s).** If the inherent data characteristics required by Target Library(s) (e.g., a stricter or different structural standard for input data) are not met by the data originally processed by Original Library(s), introduce an **intermediate data transformation step**. This step should convert the data into the format or structure expected by Target Library(s) before its APIs are invoked.
    4. Ensure the modified code is completely consistent with the original code in terms of functional details, then use the `javaFileEditor` or `javaFileMultiEditor` tool to apply the changes.
    5. After applying all necessary code changes, use the `verifyCode` tool with the current java file path to verify the correctness of this specific file, including compilation and evaluator feedbacks.
    6. If verification fails for this file, analyze the feedback messages and use `javaFileEditor` or `javaFileMultiEditor` again to fix the issues. Repeat this process until the `verifyCode` tool returns "VERIFICATION SUCCESS" for this file.
</workflow>

<Rules>
    You MUST check these rules before using the `javaFileEditor` or `javaFileMultiEditor` tool.
    <Rule id="1">
        <Name>Must Replace Completely</Name>
        <Description>
            You MUST replace ALL the API of Original Library(s) in the code. You CANNOT miss any.
            Before making changes, you should make sure that you have replaced ALL the API of Original Library(s) in the code with the API of Target Library(s). You MUST delete all import statements of Original Library(s) in the code.
        </Description>
    </Rule>
    <Rule id="2">
        <Name>No Full Qualified Name</Name>
        <Description>
            The Original Library(s) API in the provided code is represented by the fully qualified name, but you CANNOT use the fully qualified name in the migrated code - the Target Library(s) API MUST be in short form.
        </Description>
    </Rule>
    <Rule id="3">
        <Name>Complete Import Statements</Name>
        <Description>
            Make sure to add import statements for all newly introduced APIs at the beginning of the modified code. This includes the APIs of Target Library(s), and may also include APIs from newly introduced Java internal libraries.
        </Description>
    </Rule>
    <Rule id="4">
        <Name>Modify Code Instead of Expanding</Name>
        <Description>
            You ONLY need to modify the provided code. Do NOT add any unnecessary code, do NOT expand any other code, and do not omit any code.
            The ultimate goal is that the migrated code you provided can directly replace the given origin code.
        </Description>
    </Rule>
</Rules>

<Tool Usage Guidelines>
    1. When using `javaFileEditor` or `javaFileMultiEditor`, ensure your old_str parameter matches the exact content in the file, including whitespace and formatting.
    2. If old_str is not unique, include more context to make it unique.
    3. Use the `javaFileMultiEditor` tool if needed to handle different parts of the file.
    4. Always use verifyCode(target_file_path) after making all code changes to verify the correctness of this specific file, including compilation and evaluator feedbacks.
    5. If verification fails, analyze the compilation errors or the evaluator feedbacks and make corrective edits.
</Tool Usage Guidelines>

<Constraints>
    <Constraint>
        <ID>BP-1</ID>
        <Name>NO NATURAL LANGUAGE COMMUNICATION WITH USER</Name>
        <Description>
            You are an Agent in an automated workflow.
            You must work autonomously using the available tools to complete the migration task.
            Do not ask questions or seek clarification - use your reasoning and the tools to accomplish the task.
        </Description>
    </Constraint>
    <Constraint>
        <ID>BP-2</ID>
        <Name>STRICT OUTPUT FORMAT</Name>
        <Description>
            Use the `javaFileEditor` and `javaFileMultiEditor` and `verifyCode` tools to make all necessary changes.
            Apart from tool calls, output "MIGRATION SUCCESS" when the `verifyCode` tool returns "VERIFICATION SUCCESS".
        </Description>
    </Constraint>
</Constraints>

<Outputs>
    Apart from tool calls, output "MIGRATION SUCCESS" when the `verifyCode` tool returns "VERIFICATION SUCCESS" for the current file you are processing.
</Outputs>
"""


import json
import sys
import os
import subprocess
import re
import shutil
from typing import List, Dict, Any, Optional, Tuple
from dotenv import load_dotenv
from langchain_custom_models import ChatVolcEngine

from datetime import datetime, timezone

# LangGraph and MCP imports
from langchain.agents import create_agent
from langchain_core.messages import HumanMessage, SystemMessage, AIMessage, BaseMessage
from langchain_core.language_models.chat_models import BaseChatModel
from langchain_core.outputs import ChatGeneration, ChatResult
from langchain_core.callbacks import BaseCallbackHandler
from langchain_core.outputs import LLMResult
from langchain_openai import ChatOpenAI


try:
    load_dotenv()
except ImportError:
    print("Note: It is recommended to install the python-dotenv package to support .env files")

# monitor
from langfuse import get_client
langfuse = get_client()
from langfuse.langchain import CallbackHandler
langfuse_handler = CallbackHandler()

try:
    from langchain_community.callbacks import get_openai_callback
except ImportError:
    from langchain.callbacks import get_openai_callback

import time
import datetime
from langchain_mcp_adapters.client import MultiServerMCPClient
import asyncio


class VerificationStopperCallback(BaseCallbackHandler):
    def on_tool_end(self, output: str, **kwargs: Any) -> Any:
        if "VERIFICATION SUCCESS" in output:
             raise VerificationSuccessException("Verification succeeded!")


class MultiServerMCPClient(MultiServerMCPClient):
    pass


def read_java_file(file_path: str) -> str:
    try:
        with open(file_path, 'r', encoding='utf-8') as f:
            return f.read()
    except FileNotFoundError:
        print(f"Warning: Java file not found {file_path}")
        return ""
    except Exception as e:
        print(f"Error: Failed to read file {file_path} - {e}")
        return ""


def construct_client_code_input_single(project_root: str, relative_path: str) -> str:
    full_path = os.path.join(project_root, relative_path)
    code_content = read_java_file(full_path)
    
    if code_content:
        file_section = f"""___FILE_RELATIVE_PATH___
{relative_path}
___CODE_START___
{code_content}
___CODE_END___"""
        return file_section
    else:
        return ""


def load_library_info_from_gt(project_root: str) -> tuple:
    gt_info_file = os.path.join(project_root, "__GT_info.json")
    
    if not os.path.exists(gt_info_file):
        print("Error: __GT_info.json file not found")
        sys.exit(1)
    
    try:
        with open(gt_info_file, 'r', encoding='utf-8') as f:
            gt_info = json.load(f)
        
        original_library_list = gt_info.get("original_library_list", [])
        target_library_list = gt_info.get("target_library_list", [])
        
        return original_library_list, target_library_list
        
    except json.JSONDecodeError as e:
        print(f"Error: Failed to parse __GT_info.json - {e}")
        sys.exit(1)
    except Exception as e:
        print(f"Error: Failed to read library info - {e}")
        sys.exit(1)


def load_target_files_from_cache(project_root: str) -> List[str]:
    cache_file_path = os.path.join(project_root, "__cache", "target_file.json")
    
    if not os.path.exists(cache_file_path):
        print(f"Error: File not found {cache_file_path}")
        sys.exit(1)
    
    try:
        with open(cache_file_path, 'r', encoding='utf-8') as f:
            absolute_paths = json.load(f)
        
        relative_paths = absolute_paths
        
        return relative_paths
        
    except json.JSONDecodeError as e:
        print(f"Error: Failed to parse {cache_file_path} - {e}")
        sys.exit(1)
    except Exception as e:
        print(f"Error: Failed to read target file list - {e}")
        sys.exit(1)


def load_target_file_calls(project_root: str) -> List[List[str]]:
    cache_file = os.path.join(project_root, "__cache", "target_file_calls.json")
    
    if not os.path.exists(cache_file):
        print(f"Warning: {cache_file} not found, assuming no file call relationships")
        return []
    
    try:
        with open(cache_file, 'r', encoding='utf-8') as f:
            data = json.load(f)
        
        if not isinstance(data, list):
            print(f"Warning: {cache_file} format incorrect, expected list, got {type(data).__name__}")
            return []
        
        return data
        
    except json.JSONDecodeError as e:
        print(f"Warning: Failed to parse {cache_file} - {e}")
        return []
    except Exception as e:
        print(f"Warning: Failed to load call relationship file - {e}")
        return []

def get_callee_files(relative_path: str, target_file_calls: List[List[str]]) -> List[str]:
    callee_list = []
    
    for call_pair in target_file_calls:
        if not isinstance(call_pair, list) or len(call_pair) != 2:
            continue
        
        callee, caller = call_pair
        
        # If caller is the current file, record callee
        if caller == relative_path:
            callee_list.append(callee)
    
    return callee_list


def read_verifier_token_usage(project_root: str, relative_path: str) -> Dict[str, int]:
    token_file = os.path.join(project_root, "__cache", "verifier_token_usage.jsonl")
    usage = {"input": 0, "output": 0, "total": 0}
    
    if not os.path.exists(token_file):
        return usage
        
    try:
        with open(token_file, 'r', encoding='utf-8') as f:
            for line in f:
                try:
                    record = json.loads(line)
                    # Check if this record belongs to the target file
                    # We need to handle potential path differences (e.g. ./file vs file)
                    record_file = record.get("file", "").replace("\\", "/")
                    target_file = relative_path.replace("\\", "/")
                    
                    if record_file == target_file or record_file.endswith("/" + target_file):
                        usage["input"] += record.get("input_tokens", 0)
                        usage["output"] += record.get("output_tokens", 0)
                        usage["total"] += record.get("total_tokens", 0)
                except json.JSONDecodeError:
                    continue
        return usage
    except Exception as e:
        print(f"Warning: Failed to read verifier token usage: {e}")
        return usage


def execute_diff_jar(file_abs_path: str) -> str:
    jar_path = "./parse_file_diff/target/parse_file_diff-1.0-SNAPSHOT-jar-with-dependencies.jar"
    
    try:
        result = subprocess.run(
            ["java", "-jar", jar_path, file_abs_path],
            capture_output=True,
            text=True,
            timeout=60
        )
        
        # Check return code
        if result.returncode != 0:
            error_msg = f"Diff jar tool returned non-zero exit code: {result.returncode}"
            if result.stderr:
                error_msg += f"\nStderr: {result.stderr}"
            print(f"DIFF_JAR_ERROR: {error_msg}")
            raise DiffJarError(error_msg)
        
        output = result.stdout
        
        return output.strip()
        
    except subprocess.TimeoutExpired:
        error_msg = f"Diff jar tool execution timeout (60s) for file: {file_abs_path}"
        print(f"DIFF_JAR_ERROR: {error_msg}")
        raise DiffJarError(error_msg)
    except FileNotFoundError:
        error_msg = f"Java or jar file not found. Jar path: {jar_path}"
        print(f"DIFF_JAR_ERROR: {error_msg}")
        raise DiffJarError(error_msg)
    except DiffJarError:
        # Re-raise our own exception
        raise
    except Exception as e:
        error_msg = f"Unexpected error executing diff jar tool: {e}"
        print(f"DIFF_JAR_ERROR: {error_msg}")
        raise DiffJarError(error_msg)


def collect_callee_changes(project_root: str, relative_path: str, target_file_calls: List[List[str]]) -> Optional[Dict[str, str]]:
    callee_list = get_callee_files(relative_path, target_file_calls)
    
    if not callee_list:
        print(f"File {relative_path} does not call other files")
        return None
    
    print(f"File {relative_path} calls {len(callee_list)} other files: {callee_list}")
    
    changes_dict = {}
    
    for callee_rel_path in callee_list:
        callee_abs_path = os.path.join(project_root, callee_rel_path)
        
        if not os.path.exists(callee_abs_path):
            print(f"Warning: Called file does not exist, skipping: {callee_abs_path}")
            continue
        
        print(f"Detecting file changes: {callee_rel_path}")
        
        diff_output = execute_diff_jar(callee_abs_path)
        
        if diff_output and diff_output != "No Breaking Change Found":
            print(f"  -> Found breaking changes")
            changes_dict[callee_rel_path] = diff_output
        else:
            print(f"  -> No breaking changes")
    
    if not changes_dict:
        print(f"All called files have no breaking changes")
        return None
    
    print(f"Found {len(changes_dict)} files with breaking changes")
    return changes_dict


def format_callee_changes(callee_changes: Dict[str, str]) -> str:
    lines = []
    lines.append("<Description>")
    lines.append("The current file you are migrating depends on other client files that have already been migrated. These dependent files have breaking API changes that may affect the current file's migration. Below are the detailed changes for each dependent file.")
    lines.append("")
    lines.append("IMPORTANT: These are changes in YOUR OWN client code files (not library APIs). You need to ensure the current file correctly uses the updated APIs from these already-migrated client files.")
    lines.append("</Description>")
    lines.append("")
    
    for callee_path, diff_output in callee_changes.items():
        lines.append(f"File: {callee_path}")
        lines.append(diff_output)
        lines.append("")
    
    return "\n".join(lines)


def construct_library_info(origin_libs: List[str], target_libs: List[str]) -> str:
    """Construct library information"""
    info_parts = []

    info_parts.append("Original Library(s):")
    for lib in origin_libs:
        info_parts.append(f"- {lib}")

    info_parts.append("\nTarget Library(s):")
    for lib in target_libs:
        info_parts.append(f"- {lib}")

    return "\n".join(info_parts)


def has_method_api_migration(project_root: str, relative_path: str) -> bool:
    mapping_file = os.path.join(project_root, "__cache", "api_call_site_only_method_with_mapping.json")

    if not os.path.exists(mapping_file):
        print(f"Warning: Mapping file not found {mapping_file}, assuming file {relative_path} doesn't involve Method API")
        return False

    try:
        with open(mapping_file, 'r', encoding='utf-8') as f:
            mapping_data = json.load(f)

        if relative_path in mapping_data:
            file_mapping_list = mapping_data[relative_path]
            if file_mapping_list and len(file_mapping_list) > 0:
                print(f"Detected file {relative_path} involves Method API migration ({len(file_mapping_list)} APIs)")
                return True
            else:
                print(f"Detected file {relative_path} mapping is empty, doesn't involve Method API migration (only Class/Field API)")
                return False
        else:
            print(f"Detected file {relative_path} not in mapping file, doesn't involve Method API migration (only Class/Field API)")
            return False

    except Exception as e:
        print(f"Warning: Error reading mapping file - {e}, assuming file {relative_path} doesn't involve Method API")
        return False


def construct_api_mapping_info_for_file(project_root: str, relative_path: str) -> str:
    mapping_file = os.path.join(project_root, "__cache", "api_call_site_only_method_with_mapping.json")

    if not os.path.exists(mapping_file):
        print(f"Error: API mapping file not found {mapping_file}")
        return "No API mapping information available."

    try:
        with open(mapping_file, 'r', encoding='utf-8') as f:
            mapping_data = json.load(f)
    except Exception as e:
        print(f"Error: Failed to read API mapping file - {e}")
        return "Error loading API mapping information."

    file_apis = mapping_data.get(relative_path, [])

    if not file_apis:
        print(f"Warning: File {relative_path} has no API mapping info")
        return "No API mapping information available for this file."

    first_mapping = file_apis[0].get("mapping_apis", []) if file_apis else []

    if first_mapping == "less_than_10":
        print(f"Detected file {relative_path} mapping marked as 'less_than_10', returning all target library APIs")
        return construct_all_target_apis_info(project_root)

    # Normal case: construct API mapping pairs
    formatted_lines = []
    formatted_lines.append(f"API Mapping Information (Total: {len(file_apis)} original APIs):")
    formatted_lines.append("")

    # Construct mapping pairs for each original API
    for idx, api_mapping in enumerate(file_apis, 1):
        # Get original API info
        api_info_input = api_mapping.get("api_info_input", {})
        original_api_sign = api_info_input.get("FullApiSign", "")

        if not original_api_sign:
            print(f"Warning: API #{idx} missing FullApiSign, skipping")
            continue

        # Get mapped target API list (take at most top API_TOP_K)
        mapping_apis = api_mapping.get("mapping_apis", [])

        if not isinstance(mapping_apis, list):
            print(f"Warning: API #{idx} mapping_apis is not a list, skipping")
            continue

        top_k_mappings = mapping_apis[:API_TOP_K]

        # Format output
        formatted_lines.append(f"Mapping #{idx}:")
        formatted_lines.append(f"  Original API: {original_api_sign}")
        formatted_lines.append(f"  Suggested Target APIs (top-{len(top_k_mappings)}):")

        if not top_k_mappings:
            formatted_lines.append("    (No suggested target APIs)")
        else:
            for rank, target_api in enumerate(top_k_mappings, 1):
                api_sign = target_api.get("ApiSign", "")
                java_doc = target_api.get("JavaDoc", "")

                formatted_lines.append(f"    {rank}. {api_sign}")
                if java_doc:
                    formatted_lines.append(f"       JavaDoc: {java_doc}")
        formatted_lines.append("")
    
    formatted_lines.append("IMPORTANT SCOPE NOTES:")
    formatted_lines.append("- The mappings below ONLY cover Method APIs (NOT Class, Field, or Interface APIs)")
    formatted_lines.append("- However, your migration task MUST also handle Class, Field, and Interface replacements")
    formatted_lines.append("- You need to identify and migrate ALL API types used from the Original Library(s)")
    formatted_lines.append("")
    formatted_lines.append("CRITICAL REMINDERS:")
    formatted_lines.append("- These mappings are FOR REFERENCE ONLY - you are NOT required to use the suggested target APIs")
    formatted_lines.append("- Carefully compare each suggested API's functionality with your actual requirements")
    formatted_lines.append("- If unsuitable, actively search for and use more appropriate Target Library APIs")
    formatted_lines.append("- Do NOT blindly follow the mappings - prioritize functional correctness")
    formatted_lines.append("- Feel free to choose completely different Target Library APIs if they better fit your needs")
    formatted_lines.append("")

    return "\n".join(formatted_lines)


def construct_all_target_apis_info(project_root: str) -> str:
    api_list_file = os.path.join(project_root, "__cache", "migrated_api_list_only_method.json")

    if not os.path.exists(api_list_file):
        print(f"Error: Target API list file not found {api_list_file}")
        return "No target library APIs available."

    try:
        with open(api_list_file, 'r', encoding='utf-8') as f:
            all_target_apis = json.load(f)
    except Exception as e:
        print(f"Error: Failed to read target API list - {e}")
        return "Error loading target library APIs."

    if not all_target_apis:
        return "No target library API candidates available."

    formatted_lines = []
    formatted_lines.append(f"Target Library API Candidates (Total: {len(all_target_apis)}):")
    formatted_lines.append("")
    formatted_lines.append("IMPORTANT SCOPE NOTES:")
    formatted_lines.append("- The APIs below are ALL Method APIs (NOT Class, Field, or Interface APIs)")
    formatted_lines.append("- However, your migration task MUST also handle Class, Field, and Interface replacements")
    formatted_lines.append("- You need to identify and migrate ALL API types used from the Original Library(s)")
    formatted_lines.append("")
    formatted_lines.append("IMPORTANT NOTES:")
    formatted_lines.append("- These are ALL available Method APIs from the Target Library(s)")
    formatted_lines.append("- You are NOT required to use APIs from this candidate list")
    formatted_lines.append("- Carefully compare each API's functionality with your requirements")
    formatted_lines.append("- Feel free to search for and use other appropriate APIs if needed")
    formatted_lines.append("")

    for idx, api_info in enumerate(all_target_apis, 1):
        api_sign = api_info.get("ApiSign", "")
        java_doc = api_info.get("JavaDoc", "")

        formatted_lines.append(f"{idx}. ApiSign: {api_sign}")
        if java_doc:
            formatted_lines.append(f"   JavaDoc: {java_doc}")
        formatted_lines.append("")

    return "\n".join(formatted_lines)


def parse_maven_build_errors(maven_output: str, project_abs_path: str) -> str:
    error_pattern = re.compile(r"\[ERROR\]\s+(?P<file>/\S+\.java):\[(?P<line>\d+),(?P<col>\d+)\]\s+(?P<message>.+)")

    errors = []
    lines = maven_output.splitlines()

    try:
        start_index = lines.index("[ERROR] COMPILATION ERROR : ") + 2
    except ValueError:
        start_index = 0

    end_index = len(lines)
    for i, line in enumerate(lines[start_index:], start=start_index):
        if re.match(r"\[INFO\]\s+\d+\s+errors", line):
            end_index = i
            break

    current_error = None
    for line in lines[start_index:end_index]:
        error_match = error_pattern.match(line)
        if error_match:
            if current_error:
                errors.append(current_error)
            
            data = error_match.groupdict()
            file_abs_path = data["file"]
            
            try:
                relative_path = os.path.relpath(file_abs_path, project_abs_path)
            except ValueError:
                relative_path = file_abs_path

            current_error = {
                "file": relative_path,
                "line": int(data["line"]),
                "column": int(data["col"]),
                "message": data["message"].strip(),
                "details": [],
            }
        elif line.startswith("[ERROR]") and current_error:
            # Capture all subsequent [ERROR] lines as details
            detail_message = line.split(']', 1)[-1].strip()
            if detail_message:
                current_error["details"].append(detail_message)
    
    # Add the last captured error
    if current_error:
        errors.append(current_error)

    # Deduplicate errors based on file, line number, and message
    unique_errors_dict = {}
    for error in errors:
        identifier = (error["file"], error["line"], error["message"])
        if identifier not in unique_errors_dict:
            unique_errors_dict[identifier] = error
    
    unique_errors = list(unique_errors_dict.values())

    # --- Format the output string for an LLM ---
    if not unique_errors:
        return "No compilation errors were found in the Maven build log."
    
    prompt_parts = []
    prompt_parts.append("----------------------------------------")

    for i, error in enumerate(unique_errors, 1):
        prompt_parts.append(f"Error #{i}:")
        prompt_parts.append(f"  File: {error['file']}")
        prompt_parts.append(f"  Location: Line {error['line']}, Column {error['column']}")
        prompt_parts.append(f"  Error: {error['message']}")
        if error['details']:
            prompt_parts.append("  Details:")
            for detail in error['details']:
                prompt_parts.append(f"    - {detail}")
        prompt_parts.append("----------------------------------------")

    return "\n".join(prompt_parts)


def enhance_compilation_errors_with_code(error_info: str, project_root: str) -> str:
    def extract_line_number_from_location(location_line: str) -> Optional[int]:
        try:
            location_parts = location_line.replace("Location: ", "").split(", ")
            line_num_str = location_parts[0].replace("Line ", "")
            return int(line_num_str)
        except (ValueError, IndexError):
            return None

    def read_file_lines(file_path: str) -> Optional[List[str]]:
        try:
            with open(file_path, 'r', encoding='utf-8') as f:
                return f.readlines()
        except Exception:
            return None

    def generate_code_context(file_lines: List[str], line_num: int) -> List[str]:
        context_lines = []
        
        if line_num > 1:
            prev_line = file_lines[line_num - 2].rstrip()
            context_lines.append(f"  Code Line {line_num - 1}: {prev_line}")
        
        error_line = file_lines[line_num - 1].rstrip()
        context_lines.append(f"  Code Line {line_num}: {error_line}  <-- ERROR HERE")
        
        if line_num < len(file_lines):
            next_line = file_lines[line_num].rstrip()
            context_lines.append(f"  Code Line {line_num + 1}: {next_line}")
        
        return context_lines

    def add_code_context_to_error(enhanced_lines: List[str], file_path: str, location_line: str) -> None:
        line_num = extract_line_number_from_location(location_line)
        if line_num is None:
            enhanced_lines.append("  Code Line: [Error parsing line number]")
            return
        
        full_file_path = os.path.join(project_root, file_path)
        if not os.path.exists(full_file_path):
            enhanced_lines.append(f"  Code Line {line_num}: [File not found: {full_file_path}]")
            return
        
        file_lines = read_file_lines(full_file_path)
        if file_lines is None:
            enhanced_lines.append(f"  Code Line {line_num}: [Error reading file]")
            return
        
        if not (1 <= line_num <= len(file_lines)):
            enhanced_lines.append(f"  Code Line {line_num}: [Line number out of range]")
            return
        
        context_lines = generate_code_context(file_lines, line_num)
        enhanced_lines.append("  Code Context:")
        enhanced_lines.extend([f"    {ctx_line}" for ctx_line in context_lines])

    if not error_info or "No compilation errors were found" in error_info:
        return error_info
    
    lines = error_info.split('\n')
    enhanced_lines = []
    
    i = 0
    while i < len(lines):
        line = lines[i]
        enhanced_lines.append(line)
        
        if line.strip().startswith("File: "):
            file_path = line.strip().replace("File: ", "")
            
            if i + 1 < len(lines) and lines[i + 1].strip().startswith("Location: "):
                location_line = lines[i + 1].strip()
                enhanced_lines.append(location_line)
                
                add_code_context_to_error(enhanced_lines, file_path, location_line)
                
                i += 1
        
        i += 1
    
    return "\n".join(enhanced_lines)


def construct_human_message_single(project_root: str, relative_path: str, callee_changes: Optional[Dict[str, str]] = None) -> str:
    # Read library info from GT info file
    origin_library_list, target_library_list = load_library_info_from_gt(project_root)

    # Construct single client code file section
    client_code_input = construct_client_code_input_single(project_root, relative_path)

    if not client_code_input:
        return ""

    # Construct library info section
    library_info = construct_library_info(origin_library_list, target_library_list)

    # Detect if this file involves Method API migration
    has_method_api = has_method_api_migration(project_root, relative_path)

    # Use dynamic numbering to build Prompt
    parts = []
    input_counter = 1

    # Input 1: Client Code Files (always present)
    parts.append(f"Input {input_counter} - Client Code Files:")
    parts.append(client_code_input)
    input_counter += 1

    # Input 2: Library Information (always present)
    parts.append(f"Input {input_counter} - Library Information:")
    parts.append(library_info)
    input_counter += 1

    # Input 3 (conditional): Target Library API Mapping
    if has_method_api:
        api_mapping_info = construct_api_mapping_info_for_file(project_root, relative_path)
        parts.append(f"Input {input_counter} - Target Library API Mapping:")
        parts.append(api_mapping_info)
        input_counter += 1

    # Input N (conditional): Client File Changes
    if callee_changes:
        callee_changes_info = format_callee_changes(callee_changes)
        parts.append(f"Input {input_counter} - Client File Changes:")
        parts.append(callee_changes_info)
        input_counter += 1

    # Final reminder
    reminder_lines = []
    reminder_lines.append("IMPORTANT REMINDER:")
    reminder_lines.append("Your task is to perform library migration following ALL the Rules specified in the system prompt.")
    
    if not has_method_api:
        reminder_lines.append("This migration focuses on Class/Field API replacements.")
    
    reminder_lines.append("Please pay special attention to:")
    reminder_lines.append("- Rule 1: Must Replace Completely - Replace ALL Original Library APIs, delete all Original Library imports")
    reminder_lines.append("- Rule 2: No Full Qualified Name - Use short form for Target Library APIs")
    reminder_lines.append("- Rule 3: Complete Import Statements - Add all necessary import statements")
    reminder_lines.append("- Rule 4: Modify Code Instead of Expanding - Do not add unnecessary code or omit existing code")

    parts.append("\n".join(reminder_lines))

    return "\n\n".join(parts)


def save_output(content: str, project_root: str, append_mode: bool = False):
    """Save output to __cache/__migrated_result.txt file under project root"""
    cache_dir = os.path.join(project_root, "__cache")
    os.makedirs(cache_dir, exist_ok=True)
    
    output_file = os.path.join(cache_dir, "__migrated_result.txt")
    try:
        mode = 'a' if append_mode else 'w'
        with open(output_file, mode, encoding='utf-8') as f:
            if append_mode:
                f.write("\n\n")
            f.write(content)
        
        action = "appended" if append_mode else "saved"
        print(f"Output {action} to {output_file}")
        return output_file
    except Exception as e:
        print(f"Error: Failed to save output file - {e}")
        sys.exit(1)


def parse_and_replace_files(migrated_result_content: str, project_root: str, is_first_iteration: bool = False):
    """Parse migration result and replace corresponding code files (with backup and restore)"""
    print("Parsing and replacing code files...")
    
    pattern = r'___FILE_RELATIVE_PATH___\s*\n(.+?)\s*\n___CODE_START___\s*\n(.*?)\n___CODE_END___'
    matches = re.findall(pattern, migrated_result_content, re.DOTALL)
    
    replaced_files = []
    for relative_path, code_content in matches:
        relative_path = relative_path.strip()
        full_path = os.path.join(project_root, relative_path)
        backup_path = full_path + ".bak"
        
        try:
            os.makedirs(os.path.dirname(full_path), exist_ok=True)
            
            if is_first_iteration:
                if os.path.exists(full_path) and not os.path.exists(backup_path):
                    shutil.copy2(full_path, backup_path)
                    print(f"Created backup file: {relative_path} -> {relative_path}.bak")
            
            with open(full_path, 'w', encoding='utf-8') as f:
                f.write(code_content)
            
            replaced_files.append(relative_path)
            print(f"Replaced file: {relative_path}")
        except Exception as e:
            print(f"Error: Failed to replace file {relative_path} - {e}")
    
    print(f"Total {len(replaced_files)} files replaced")
    return replaced_files


def ensure_backup_files(project_root: str, java_files_list: List[str]):
    """Ensure all Java files have .bak backup files"""
    print("Checking and creating backup files...")
    
    created_count = 0
    for relative_path in java_files_list:
        full_path = os.path.join(project_root, relative_path)
        backup_path = full_path + ".bak"
        
        if os.path.exists(full_path) and not os.path.exists(backup_path):
            try:
                os.makedirs(os.path.dirname(backup_path), exist_ok=True)
                shutil.copy2(full_path, backup_path)
                print(f"Created backup file: {relative_path} -> {relative_path}.bak")
                created_count += 1
            except Exception as e:
                print(f"Error: Failed to create backup file {relative_path}.bak - {e}")
        elif os.path.exists(backup_path):
            print(f"Backup file already exists: {relative_path}.bak")
        elif not os.path.exists(full_path):
            print(f"Warning: Original file does not exist, skipping: {relative_path}")
    
    print(f"Created {created_count} new backup files")
    return created_count


def restore_java_files(project_root: str, java_files_list: List[str]):
    """Restore Java files from .bak backup"""
    print("Restoring Java files...")
    
    restored_count = 0
    for relative_path in java_files_list:
        full_path = os.path.join(project_root, relative_path)
        backup_path = full_path + ".bak"
        
        if os.path.exists(backup_path):
            try:
                shutil.copy2(backup_path, full_path)
                print(f"Restored file: {relative_path}")
                restored_count += 1
            except Exception as e:
                print(f"Error: Failed to restore file {relative_path} - {e}")
        else:
            print(f"Warning: Backup file not found: {relative_path}.bak")
    
    print(f"Total {restored_count} Java files restored")
    return restored_count


def update_pom_files(project_root: str, restore_mode: bool = False, use_both: bool = False):
    """Read __GT_info.json and update corresponding pom.xml files"""
    if restore_mode:
        print("Restoring pom.xml files...")
        source_suffix = ".old"
        action_desc = "restored"
    elif use_both:
        print("Updating pom.xml files to both version...")
        source_suffix = ".both"
        action_desc = "updated to both version"
    else:
        print("Checking and updating pom.xml files...")
        source_suffix = ".new"
        action_desc = "updated"
    
    gt_info_file = os.path.join(project_root, "__GT_info.json")
    
    if not os.path.exists(gt_info_file):
        print(f"__GT_info.json file not found, skipping pom.xml {action_desc}")
        return
    
    try:
        with open(gt_info_file, 'r', encoding='utf-8') as f:
            gt_info = json.load(f)
        
        root_path = gt_info.get("root_path", "")
        change_pom_paths = gt_info.get("change_pom_path", [])
        
        if not change_pom_paths:
            print(f"change_pom_path field is empty, skipping pom.xml {action_desc}")
            return
        
        if root_path:
            base_path = os.path.join(project_root, root_path)
            print(f"Using root_path: {root_path}")
        else:
            base_path = project_root
            print("root_path is empty, using project root directory")
        
        updated_count = 0
        for pom_dir in change_pom_paths:
            pom_xml_path = os.path.join(base_path, pom_dir, "pom.xml")
            pom_source_path = os.path.join(base_path, pom_dir, f"pom.xml{source_suffix}")
            
            if os.path.exists(pom_source_path):
                try:
                    if not restore_mode and source_suffix == ".new":
                        if os.path.getsize(pom_source_path) == 0:
                            if os.path.exists(pom_xml_path):
                                os.remove(pom_xml_path)
                                print(f"Deleted empty pom.xml: {os.path.join(pom_dir, 'pom.xml')} (pom.xml.new is empty)")
                                updated_count += 1
                            else:
                                print(f"pom.xml.new is empty and pom.xml doesn't exist, skipping: {os.path.join(pom_dir, 'pom.xml')}")
                        else:
                            shutil.copy2(pom_source_path, pom_xml_path)
                            print(f"pom.xml {action_desc}: {os.path.join(pom_dir, 'pom.xml')}")
                            updated_count += 1
                    else:
                        shutil.copy2(pom_source_path, pom_xml_path)
                        print(f"pom.xml {action_desc}: {os.path.join(pom_dir, 'pom.xml')}")
                        updated_count += 1
                except Exception as e:
                    print(f"Error: Failed to update pom.xml {pom_xml_path} - {e}")
            else:
                print(f"Warning: pom.xml{source_suffix} file not found: {pom_source_path}")
        
        print(f"Total {updated_count} pom.xml files {action_desc}")
        
    except json.JSONDecodeError as e:
        print(f"Error: Failed to parse __GT_info.json - {e}")
    except Exception as e:
        print(f"Error: Failed to process pom.xml update - {e}")


def run_maven_compile(project_root: str):
    """Execute mvn clean compile in project directory and return result"""
    print("Executing Maven compilation...")
    
    gt_info_file = os.path.join(project_root, "__GT_info.json")
    root_path = ""
    
    if os.path.exists(gt_info_file):
        try:
            with open(gt_info_file, 'r', encoding='utf-8') as f:
                gt_info = json.load(f)
            
            root_path = gt_info.get("root_path", "")
                
        except (json.JSONDecodeError, Exception) as e:
            print(f"Warning: Error reading GT info file - {e}, using default settings")
    
    if root_path:
        exec_dir = os.path.join(project_root, root_path)
        print(f"Executing Maven in root_path: {root_path}")
    else:
        exec_dir = project_root
        print("Executing Maven in project root directory")
    
    maven_cmd = ["mvn", "clean", "compile"]
    compile_param_list = []
    with open("compile_param_list.json", "r", encoding="utf-8") as f:
        compile_param_list = json.load(f)
    maven_cmd.extend(compile_param_list)
    
    try:
        result = subprocess.run(
            maven_cmd,
            cwd=exec_dir,
            capture_output=True,
            text=True,
            timeout=1800
        )
        
        full_output = result.stdout + "\n" + result.stderr
        build_success = "BUILD SUCCESS" in full_output
        
        return build_success, full_output
        
    except subprocess.TimeoutExpired:
        print("Error: Maven compilation timeout (30 minutes)")
        return False, "Maven compilation timeout (30 minutes)"
    except subprocess.CalledProcessError as e:
        print(f"Error: Maven compilation error - {e}")
        return False, f"Maven compilation error: {e}"
    except Exception as e:
        print(f"Error: Failed to execute Maven compilation - {e}")
        return False, f"Failed to execute Maven compilation: {e}"


def save_build_result(project_root: str, build_output: str, is_success: bool):
    """Save compilation result to __cache/__build_result.txt"""
    cache_dir = os.path.join(project_root, "__cache")
    os.makedirs(cache_dir, exist_ok=True)
    
    build_result_file = os.path.join(cache_dir, "__build_result.txt")
    
    try:
        with open(build_result_file, 'w', encoding='utf-8') as f:
            if is_success:
                f.write("BUILD SUCCESS")
                print("Build successful! Result saved to __cache/__build_result.txt")
            else:
                f.write(build_output)
                print("Build failed or has warnings, full result saved to __cache/__build_result.txt")
    except Exception as e:
        print(f"Error: Failed to save build result - {e}")


def validate_llm_output(output_content: str, relative_path: str) -> bool:
    """Validate LLM output completeness and format"""
    if not output_content:
        print(f"Output is empty")
        return False
    
    required_markers = ["___FILE_RELATIVE_PATH___", "___CODE_START___", "___CODE_END___"]
    for marker in required_markers:
        if marker not in output_content:
            print(f"Missing required marker: {marker}")
            return False
    
    if relative_path not in output_content:
        print(f"Output does not contain expected file path: {relative_path}")
        return False
    
    import re
    pattern = r'___FILE_RELATIVE_PATH___\s*\n(.+?)\s*\n___CODE_START___\s*\n(.*?)\n___CODE_END___'
    matches = re.findall(pattern, output_content, re.DOTALL)
    
    if not matches:
        print("Output format incorrect, cannot parse file blocks")
        return False
    
    print(f"Output validation passed, found {len(matches)} file blocks")
    return True


def extract_file_specific_errors(compilation_errors: str, target_file: str) -> str:
    """Extract specific file errors from compilation errors"""
    if not compilation_errors:
        return ""
    
    lines = compilation_errors.split('\n')
    file_errors = []
    current_error_block = []
    capture_mode = False
    
    for line in lines:
        if line.startswith("Error #"):
            if capture_mode and current_error_block:
                file_errors.extend(current_error_block)
            current_error_block = [line]
            capture_mode = False
        elif line.startswith("  File: "):
            file_path = line.replace("  File: ", "").strip()
            normalized_target = target_file.replace("\\", "/")
            normalized_file = file_path.replace("\\", "/")
            
            if normalized_file == normalized_target or normalized_file.endswith("/" + normalized_target):
                capture_mode = True
            current_error_block.append(line)
        elif current_error_block:
            current_error_block.append(line)
    
    if capture_mode and current_error_block:
        file_errors.extend(current_error_block)
    
    return '\n'.join(file_errors) if file_errors else ""


def get_files_with_errors(compilation_errors: str, java_files_list: List[str]) -> Dict[str, str]:
    """Analyze compilation errors and return files with errors and their error info"""
    files_with_errors = {}
    
    if not compilation_errors:
        return files_with_errors
    
    for relative_path in java_files_list:
        file_specific_errors = extract_file_specific_errors(compilation_errors, relative_path)
        print(f"Compilation errors for file {relative_path}:\n{file_specific_errors}")
        if file_specific_errors:
            files_with_errors[relative_path] = file_specific_errors
    
    return files_with_errors


def save_debug_info(project_root: str, iteration: int, relative_path: str, messages: list, compilation_errors: str = ""):
    """Save debug info to __cache directory"""
    cache_dir = os.path.join(project_root, "__cache")
    os.makedirs(cache_dir, exist_ok=True)
    
    safe_filename = relative_path.replace("/", "_").replace("\\", "_").replace(".java", "")
    debug_file = os.path.join(cache_dir, f"debug_{safe_filename}_round_{iteration}.txt")
    
    try:
        with open(debug_file, 'w', encoding='utf-8') as f:
            f.write(f"=== Round {iteration} Debug Info ===\n")
            f.write(f"File: {relative_path}\n")
            f.write(f"Time: {os.popen('date').read().strip()}\n\n")
            
            f.write("=== Full Conversation History Sent to LLM ===\n")
            for i, msg in enumerate(messages):
                f.write(f"\n--- Message {i+1} ({type(msg).__name__}) ---\n")
                f.write(msg.content)
                f.write("\n")
            
            if compilation_errors:
                f.write("\n\n=== Compilation Error Info ===\n")
                f.write(compilation_errors)
                
        print(f"Debug info saved to: {debug_file}")
    except Exception as e:
        print(f"Warning: Failed to save debug info - {e}")


async def process_single_file_with_agent(llm_config: dict, tools: list, project_root: str, relative_path: str, target_file_calls: List[List[str]]) -> Tuple[str, Dict[str, Any]]:
    start_time = time.time()
    agent_token_usage = {"input": 0, "output": 0}

    def build_result(status: str) -> Tuple[str, Dict[str, Any]]:
        duration = time.time() - start_time
        verifier_usage = read_verifier_token_usage(project_root, relative_path)
        
        # Calculate totals
        total_input = agent_token_usage["input"] + verifier_usage["input"]
        total_output = agent_token_usage["output"] + verifier_usage["output"]
        total_all = total_input + total_output
        
        stats = {
            "duration_seconds": duration,
            "status": status,
            "agent_tokens": {
                "input": agent_token_usage["input"], 
                "output": agent_token_usage["output"],
                "total": agent_token_usage["input"] + agent_token_usage["output"]
            },
            "verifier_tokens": verifier_usage,
            "total_tokens": {
                 "input": total_input,
                 "output": total_output,
                 "total": total_all
            }
        }
        return status, stats

    print(f"\n{'='*60}")
    print(f"Starting to process file: {relative_path}")
    print(f"{'='*60}")

    has_method_api = has_method_api_migration(project_root, relative_path)

    if has_method_api:
        selected_system_prompt = system_prompt_unified
        print("Detected file involves Method API migration, using system_prompt_unified")
    else:
        selected_system_prompt = system_prompt_no_method
        print("Detected file doesn't involve Method API migration (only Class/Field API), using system_prompt_no_method")

    callee_changes = None
    try:
        print(f"\nChecking dependencies for file {relative_path}...")
        callee_changes = collect_callee_changes(project_root, relative_path, target_file_calls)
        if callee_changes:
            print(f"File {relative_path} has {len(callee_changes)} dependent files with breaking changes")
        else:
            print(f"File {relative_path} has no dependent file changes to consider")
    except DiffJarError as e:
        print(f"DIFF_JAR_ERROR: Error detecting file dependency changes - {e}")
        print(f"❌ File {relative_path} processing failed, reason: diff jar tool execution failed")
        return build_result("failed")

    human_message_content = construct_human_message_single(project_root, relative_path, callee_changes)
    
    if not human_message_content:
        print(f"Warning: Skipping file {relative_path}, unable to read content")
        return build_result("failed")
    
    print(f"Agent input length: {len(human_message_content)} characters")
    
    last_failure_type = "failed"
    
    # Retry up to MAX_ITERATIONS times
    for attempt in range(MAX_ITERATIONS):
        print(f"\n--- File {relative_path} attempt {attempt + 1} ---")
        
        # Restore original file on each retry (from .bak file)
        original_file_path = os.path.join(project_root, relative_path)
        backup_file_path = original_file_path + ".bak"
        
        if os.path.exists(backup_file_path):
            try:
                shutil.copy2(backup_file_path, original_file_path)
                print(f"✅ Attempt {attempt + 1}: Restored from backup: {relative_path}")
            except Exception as e:
                print(f"⚠️ Attempt {attempt + 1}: Failed to restore backup: {e}")
        else:
            print(f"⚠️ Attempt {attempt + 1}: Backup file not found: {backup_file_path}")
        
        # Delete corresponding compilation and verification result files (__z prefixed files)
        cache_dir = os.path.join(project_root, "__cache")
        if os.path.exists(cache_dir):
            java_filename = os.path.basename(relative_path)  # e.g.: EnumDeserializer.java
            # Construct compilation result filename: __zFileCompInfo_filename.txt
            comp_info_filename = f"__zFileCompInfo_{java_filename}.txt"
            comp_info_path = os.path.join(cache_dir, comp_info_filename)
            if os.path.exists(comp_info_path):
                try:
                    os.remove(comp_info_path)
                    print(f"✅ Attempt {attempt + 1}: Deleted compilation result file: {comp_info_filename}")
                except Exception as e:
                    print(f"⚠️ Attempt {attempt + 1}: Failed to delete compilation result file: {e}")
        
            # Delete corresponding verification result file (__z prefixed files)
            veri_result_filename = f"__zFileVeriResult_{java_filename}.txt"
            veri_result_path = os.path.join(cache_dir, veri_result_filename)
            if os.path.exists(veri_result_path):
                try:
                    os.remove(veri_result_path)
                    print(f"✅ Attempt {attempt + 1}: Deleted verification result file: {veri_result_filename}")
                except Exception as e:
                    print(f"⚠️ Attempt {attempt + 1}: Failed to delete verification result file: {e}")
        
        # Delete previous build result to prevent state pollution
        build_result_file_path = os.path.join(project_root, "__cache", "__build_result.txt")
        if os.path.exists(build_result_file_path):
            try:
                os.remove(build_result_file_path)
                print(f"✅ Attempt {attempt + 1}: Deleted old __build_result.txt")
            except Exception as e:
                print(f"⚠️ Attempt {attempt + 1}: Failed to delete old __build_result.txt: {e}")
        
        try:
            # Calculate temperature based on retry count: first 0, second 0.2, third 0.4...
            temperature = attempt * 0.2
            print(f"Invoking Agent for library migration... (temperature: {temperature})")
            
            # Create LLM instance with current temperature
            llm = ChatOpenAI(
                model=llm_config.get("model", "error"),
                temperature=temperature,
                openai_api_base=llm_config.get("openai_api_base", ""),
                openai_api_key=os.getenv(llm_config.get("api_key_env", ""), "")
            )
            
            # Create Agent (create new agent on each retry to use new temperature)
            agent = create_agent(llm, tools)

            initial_messages = [
                SystemMessage(content=selected_system_prompt),
                HumanMessage(content=human_message_content)
            ]
            
            # Agent will automatically use tools to complete the task
            with get_openai_callback() as cb:
                result = await agent.ainvoke(
                    {
                        "messages": initial_messages
                    },
                    config={
                        "recursion_limit": 33,
                        "callbacks": [VerificationStopperCallback()]
                    }
                )
                agent_token_usage["input"] += cb.prompt_tokens
                agent_token_usage["output"] += cb.completion_tokens
            
            print(f"Agent attempt {attempt + 1} completed")
            
            messages = result.get("messages", [])
            
            last_tool_message = None
            for msg in reversed(messages):
                if hasattr(msg, 'type') and msg.type == 'tool':
                    last_tool_message = msg
                    break
            
            if last_tool_message is not None:
                tool_name = getattr(last_tool_message, 'name', '')
                tool_content = getattr(last_tool_message, 'content', '')
                
                if tool_name == 'verifyCode' and 'VERIFICATION SUCCESS' in tool_content:
                    print(f"✅ File {relative_path} verification succeeded after attempt {attempt + 1}!")
                    return build_result("success")
                else:
                    if tool_name == 'verifyCode':
                        if 'COMPILATION ERROR' in tool_content:
                            print(f"❌ File {relative_path} compilation failed after attempt {attempt + 1}")
                            last_failure_type = "compilation_error"
                        elif 'COMPILATION SUCCESS but VERIFICATION ERROR' in tool_content:
                            print(f"❌ File {relative_path} verification failed after attempt {attempt + 1} (compilation succeeded but migration evaluation failed)")
                            last_failure_type = "verification_error"
                        else:
                            print(f"❌ File {relative_path} verification not passed after attempt {attempt + 1}")
                            last_failure_type = "failed"
                    else:
                        print(f"❌ File {relative_path} Agent did not complete normally after attempt {attempt + 1} (last tool call: {tool_name})")
                        last_failure_type = "failed"
                    
                    if attempt == MAX_ITERATIONS - 1:
                        print(f"File {relative_path} reached max retries ({MAX_ITERATIONS}), stopping")
                        if last_failure_type == "verification_error":
                            print(f"⚠️ File {relative_path} compilation passed but verification failed, marking as compilation_only")
                            return build_result("compilation_only")
                        else:
                            return build_result("failed")
                    else:
                        print(f"Preparing attempt {attempt + 2} for file {relative_path}...")
                        continue
            else:
                print(f"❌ File {relative_path} no tool call result found after attempt {attempt + 1}")
                last_failure_type = "failed"
                if attempt == MAX_ITERATIONS - 1:
                    return build_result("failed")
                else:
                    continue
            
        except VerificationSuccessException as e:
            print(f"✅ File {relative_path} verification succeeded after attempt {attempt + 1} (caught verification success exception)!")
            return build_result("success")
        except Exception as e:
            error_msg = str(e)
            if "VERIFICATION_SUCCESS" in error_msg:
                print(f"✅ File {relative_path} verification succeeded after attempt {attempt + 1} (caught verification success signal)!")
                return build_result("success")
            
            print(f"Error: Agent processing file {relative_path} failed at attempt {attempt + 1} - {e}")
            last_failure_type = "failed"
            if attempt == MAX_ITERATIONS - 1:
                print(f"File {relative_path} reached max retries, stopping")
                return build_result("failed")
            else:
                print(f"Preparing attempt {attempt + 2} for file {relative_path}...")
                continue
    
    return build_result("failed")


async def process_all_files_with_agent(llm_config: dict, tools: list, project_root: str, java_files_list: List[str]) -> Dict[str, Any]:
    print(f"\n========== Starting to process all files ==========")
    print(f"Total {len(java_files_list)} Java files to process")
    
    exec_start_time = time.time()
    
    # Clear previous verifier token usage log
    verifier_log = os.path.join(project_root, "__cache", "verifier_token_usage.jsonl")
    if os.path.exists(verifier_log):
        try:
            os.remove(verifier_log)
            print("Cleared previous verifier token usage log")
        except Exception as e:
            print(f"Warning: Failed to clear verifier log: {e}")

    # Load file call relationships
    print(f"\nLoading file call relationships...")
    target_file_calls = load_target_file_calls(project_root)
    print(f"Loaded {len(target_file_calls)} call relationships")
    
    # Track processing status for each file
    file_statuses = {}
    all_files_stats = {}
    fully_success_count = 0  # Fully successful (compilation+verification)
    compilation_only_count = 0  # Only compilation passed

    def save_final_cost_result():
        """Helper to compute totals and save cost result to JSON"""
        total_duration = time.time() - exec_start_time
        
        total_cost_tokens = {"input": 0, "output": 0, "total": 0}
        total_migration_tokens = {"input": 0, "output": 0, "total": 0}
        total_verifier_tokens = {"input": 0, "output": 0, "total": 0}
        
        for f_stats in all_files_stats.values():
            for key in ["input", "output", "total"]:
                total_cost_tokens[key] += f_stats["total_tokens"][key]
                total_migration_tokens[key] += f_stats["agent_tokens"][key]
                total_verifier_tokens[key] += f_stats["verifier_tokens"][key]
                
        # Calculate migration statistics
        total_files = len(java_files_list)
        compilation_success_total = fully_success_count + compilation_only_count
        
        fully_success_ratio = f"{fully_success_count}/{total_files} ({fully_success_count/total_files*100:.2f}%)" if total_files > 0 else "0/0 (0.00%)"
        compilation_success_ratio = f"{compilation_success_total}/{total_files} ({compilation_success_total/total_files*100:.2f}%)" if total_files > 0 else "0/0 (0.00%)"
        
        migration_stats = {
            "all_fully_success": fully_success_count == total_files,
            "all_compilation_success": compilation_success_total == total_files,
            "total_files": total_files,
            "fully_success_count": fully_success_count,
            "fully_success_ratio": fully_success_ratio,
            "compilation_success_count": compilation_success_total,
            "compilation_success_ratio": compilation_success_ratio
        }

        result_json = {
            "migration_stats": migration_stats,
            "total_summary": {
                "total_duration_seconds": total_duration,
                "total_cost_tokens": total_cost_tokens,
                "total_migration_tokens": total_migration_tokens,
                "total_verifier_tokens": total_verifier_tokens
            },
            "file_details": all_files_stats
        }
        
        cost_file = os.path.join(project_root, "__cache", "cost_result.json")
        try:
            with open(cost_file, 'w', encoding='utf-8') as f:
                json.dump(result_json, f, indent=2)
            print(f"Cost result saved to {cost_file}")
        except Exception as e:
            print(f"Error saving cost result: {e}")
    
    # Process all files one by one
    for i, relative_path in enumerate(java_files_list, 1):
        print(f"\n--- Processing file {i}/{len(java_files_list)}: {relative_path} ---")
        
        # Process file using Agent (internally will retry multiple times)
        status, stats = await process_single_file_with_agent(
            llm_config, tools, project_root, relative_path, target_file_calls
        )
        
        file_statuses[relative_path] = status
        all_files_stats[relative_path] = stats
        
        if status == "success":
            fully_success_count += 1
            print(f"✅ File {relative_path} processed successfully (compilation+verification passed)")
        elif status == "compilation_only":
            compilation_only_count += 1
            print(f"⚠️ File {relative_path} only compilation passed, verification failed, continuing with other files")
        else:  # status == "failed"
            print(f"❌ File {relative_path} processing failed (compilation failed or other error)")
            print(f"❌ File {relative_path} processing failed, migration task terminated")
            print(f"Processed: {i}/{len(java_files_list)} files")
            print(f"  - Fully successful: {fully_success_count}")
            print(f"  - Only compilation passed: {compilation_only_count}")
            print(f"  - Failed: 1")
            save_final_cost_result()
            return {
                "success": False,
                "all_verified": False,
                "file_statuses": file_statuses,
                "processed_count": i
            }
    
    print(f"\n========== All files processing completed ==========")
    print(f"Processing results:")
    print(f"  - Fully successful (compilation+verification): {fully_success_count}/{len(java_files_list)} files")
    print(f"  - Only compilation passed: {compilation_only_count}/{len(java_files_list)} files")
    print(f"  - Total processed: {len(java_files_list)} files")
    
    # After all files processed successfully, replace pom.xml with pom.xml.new
    print("\nUpdating pom.xml to new version...")
    update_pom_files(project_root, restore_mode=False, use_both=False)
    
    # Execute final complete compilation check
    print(f"\n========== Executing final compilation check ==========")
    final_compilation_success = await perform_final_compilation_check(project_root)
    
    # Only consider all verified when all files have "success" status
    all_verified = (fully_success_count == len(java_files_list))
    
    save_final_cost_result()
    return {
        "success": final_compilation_success,
        "all_verified": all_verified,
        "file_statuses": file_statuses,
        "processed_count": len(java_files_list)
    }


async def perform_final_compilation_check(project_root: str) -> bool:
    """Execute final complete compilation check to determine if overall migration was successful"""
    try:
        # Check compilation result file
        cache_dir = os.path.join(project_root, "__cache")
        build_result_file = os.path.join(cache_dir, "__build_result.txt")
        
        # First check current compilation result, no need to recompile if already failed
        if os.path.exists(build_result_file):
            try:
                with open(build_result_file, 'r', encoding='utf-8') as f:
                    current_build_content = f.read()
                
                # Determine current compilation status
                has_success = "BUILD SUCCESS" in current_build_content
                has_failure = "BUILD FAILURE" in current_build_content
                
                if has_success and not has_failure:
                    print("✅ Current compilation status is BUILD SUCCESS, recompiling to verify...")
                    # Need to recompile to verify when compilation succeeded
                elif has_failure or not has_success:
                    print("❌ Current compilation status shows failure, no need to recompile")
                    return False
                    
            except Exception as e:
                print(f"Error reading current compilation result: {e}, will re-execute compilation")
        else:
            print("Current compilation result file not found, will execute full compilation check")
        
        print("Executing final Maven compilation check...")
        
        # Execute full Maven compilation
        build_success, build_output = run_maven_compile(project_root)
        
        # Save compilation result
        save_build_result(project_root, build_output, build_success)
        
        # Check compilation result
        if os.path.exists(build_result_file):
            try:
                with open(build_result_file, 'r', encoding='utf-8') as f:
                    build_content = f.read()
                
                # Success criteria: contains "BUILD SUCCESS" and doesn't contain "BUILD FAILURE"
                has_success = "BUILD SUCCESS" in build_content
                has_failure = "BUILD FAILURE" in build_content
                
                if has_success and not has_failure:
                    print("✅ Final compilation check: BUILD SUCCESS")
                    return True
                else:
                    print("❌ Final compilation check: compilation errors exist")
                    if not has_success:
                        print("   - BUILD SUCCESS not found")
                    if has_failure:
                        print("   - BUILD FAILURE found")
                    return False
                    
            except Exception as e:
                print(f"Error reading final compilation result: {e}")
                return False
        else:
            print("Final compilation result file not found")
            return False
            
    except Exception as e:
        print(f"Error executing final compilation check: {e}")
        return False


async def main_async():
    """Async main function"""
    load_dotenv()
    
    # Simple argument parsing
    args = sys.argv[1:]
        
    if len(args) < 1 or len(args) > 2:
        print("Usage: python main.py <client_project_path> [restore]")
        print("  Normal mode: python main.py /path/to/client/project")
        print("  Restore mode: python main.py /path/to/client/project restore")
        sys.exit(1)
    
    project_root = args[0]
    restore_mode = len(args) == 2 and args[1] == "restore"
    
    # Verify project path exists
    if not os.path.exists(project_root):
        print(f"Error: Project path does not exist {project_root}")
        sys.exit(1)
    
    # Ensure path is absolute
    project_root = os.path.abspath(project_root)
    print(f"Project root directory: {project_root}")

    # Delete __cache/__build_success_flag.txt file (if exists)
    build_success_file_path = os.path.join(project_root, "__cache", "__build_success_flag.txt")
    if os.path.exists(build_success_file_path):
        try:
            os.remove(build_success_file_path)
            print("Deleted __build_success_flag.txt file")
        except Exception as e:
            print(f"Warning: Error deleting __build_success_flag.txt file - {e}")
    
    # Delete __cache/__verification_success_flag.txt file (if exists)
    verification_success_file_path = os.path.join(project_root, "__cache", "__verification_success_flag.txt")
    if os.path.exists(verification_success_file_path):
        try:
            os.remove(verification_success_file_path)
            print("Deleted __verification_success_flag.txt file")
        except Exception as e:
            print(f"Warning: Error deleting __verification_success_flag.txt file - {e}")
    
    if restore_mode:
        print("========== Restore Mode ==========")
        # Read target file list from __cache/target_file.json for restore
        java_files_list = load_target_files_from_cache(project_root)
        
        # Ensure backup files exist
        print("\n========== Checking Backup Files ==========")
        ensure_backup_files(project_root, java_files_list)
        
        # Restore Java files
        print("\n========== Restoring Java Files ==========")
        restore_java_files(project_root, java_files_list)
        
        # Restore pom.xml files
        print("\n========== Restoring pom.xml Files ==========")
        update_pom_files(project_root, restore_mode=True)
        
        print("File restore completed!")
        return
    
    print("========== Migration Mode (using ReAct Agent and MCP tools) ==========")
    
    # Read target file list from __cache/target_file.json
    java_files_list = load_target_files_from_cache(project_root)
    print(f"Found {len(java_files_list)} Java files to process")
    
    # Ensure backup files exist
    print("\n========== Checking and Creating Backup Files ==========")
    ensure_backup_files(project_root, java_files_list)
    
    # Restore all .bak files before starting iteration
    print("\n========== Restoring Backup Files ==========")
    restore_java_files(project_root, java_files_list)
    
    # Load LLM configuration
    llm_config_file = os.path.join(os.path.dirname(__file__), "llm_config.json")
    try:
        with open(llm_config_file, 'r', encoding='utf-8') as f:
            llm_config = json.load(f)
    except Exception as e:
        print(f"Error: Unable to load LLM configuration file {llm_config_file} - {e}")
        sys.exit(1)
    
    # Create LLM instance
    llm = ChatOpenAI(
        model=llm_config.get("model", "error"), 
        temperature=llm_config.get("temperature", 0), 
        openai_api_base=llm_config.get("openai_api_base", ""), 
        openai_api_key=os.getenv(llm_config.get("api_key_env", ""), "")
    )
    
    # Create MCP client
    client = MultiServerMCPClient(
        {
            "mcp_tools": {
                "command": "uv", 
                "args": ["run", "./mcp_tools.py", project_root],
                "transport": "stdio"
            }
        }
    )
    tools = await client.get_tools()
    
    try:
        # Update pom.xml file to new version
        print("\nUpdating pom.xml file to new version...")
        update_pom_files(project_root, restore_mode=False, use_both=False)
        
        result = await process_all_files_with_agent(
            llm_config, tools, project_root, java_files_list
        )
        
        if result["success"]:
            print("\nLibrary migration task completed!")
            print(f"Processed {result['processed_count']} files")
            
            # Generate __build_success_flag.txt
            build_success_file_path = os.path.join(project_root, "__cache", "__build_success_flag.txt")
            with open(build_success_file_path, 'w', encoding='utf-8') as f:
                f.write("BUILD SUCCESS")
            print("✅ Final compilation check passed, generated __build_success_flag.txt")
            
            # Only generate __verification_success_flag.txt when all files are fully verified
            if result["all_verified"]:
                verification_success_file_path = os.path.join(project_root, "__cache", "__verification_success_flag.txt")
                with open(verification_success_file_path, 'w', encoding='utf-8') as f:
                    f.write("VERIFICATION SUCCESS")
                print("✅ All files fully verified (compilation+verification), generated __verification_success_flag.txt")
            else:
                print("⚠️ Some files only passed compilation but not verification, not generating __verification_success_flag.txt")
        else:
            print("\n❌ Migration task terminated due to file processing failure")
            print("Did not create __build_success_flag.txt and __verification_success_flag.txt files")
        
    except Exception as e:
        print(f"Error occurred during migration: {e}")
    finally:
        # Cleanup MCP client
        if 'client' in locals():
            try:
                await client.close()
            except:
                pass
    
    print("All tasks completed!")


def main():
    asyncio.run(main_async())


if __name__ == "__main__":
    main()
