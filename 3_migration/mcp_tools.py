from typing import Any, List, Optional
from mcp.server.fastmcp import FastMCP
from loguru import logger
import sys
import os
import json
import subprocess
import re
import shutil
import datetime
import difflib
from langchain_openai import ChatOpenAI
from dotenv import load_dotenv


mcp = FastMCP("mcp_tools", log_level="ERROR")


def parse_maven_build_errors(maven_output: str, project_abs_path: str) -> str:
    error_pattern = re.compile(r"\[ERROR\]\s+(?P<file>/\S+\.java):\[(?P<line>\d+),(?P<col>\d+)\]\s+(?P<message>.+)")
    error_pattern_alt = re.compile(r"^(?P<file>/\S+\.java):\[(?P<line>\d+),(?P<col>\d+)\]\s+(?P<message>.+)")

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
    i = start_index
    while i < end_index:
        line = lines[i]
        error_match = error_pattern.match(line)
        if not error_match:
            error_match = error_pattern_alt.match(line)
        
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
            
            j = i + 1
            symbol_found = False
            location_found = False
            
            while j < end_index and j < len(lines) and (not symbol_found or not location_found):
                next_line = lines[j]
                stripped_line = next_line.strip()
                
                if (next_line.startswith("[ERROR]") and error_pattern.match(next_line)) or error_pattern_alt.match(next_line):
                    break
                
                if next_line.startswith("[ERROR]") and ("symbol:" in stripped_line or "location:" in stripped_line):
                    detail_part = next_line.split(']', 1)[-1].strip()
                    current_error["details"].append(detail_part)
                    if "symbol:" in detail_part:
                        symbol_found = True
                    if "location:" in detail_part:
                        location_found = True
                    j += 1
                elif stripped_line.startswith("symbol:") or stripped_line.startswith("location:"):
                    current_error["details"].append(stripped_line)
                    if stripped_line.startswith("symbol:"):
                        symbol_found = True
                    if stripped_line.startswith("location:"):
                        location_found = True
                    j += 1
                elif stripped_line == "" or not any(keyword in stripped_line.lower() for keyword in ["symbol", "location", "variable", "class", "method"]):
                    j += 1
                else:
                    if any(keyword in stripped_line for keyword in ["variable", "class", "method"]) and "location:" not in stripped_line:
                        if current_error["details"] and "location:" in current_error["details"][-1]:
                            current_error["details"].append(stripped_line)
                    j += 1
            
            i = j - 1
        elif line.startswith("[ERROR]") and current_error and not error_pattern.match(line):
            detail_message = line.split(']', 1)[-1].strip()
            if detail_message and any(keyword in detail_message for keyword in ["symbol:", "location:", "variable", "class", "method"]):
                current_error["details"].append(detail_message)
        
        i += 1
    
    if current_error:
        errors.append(current_error)

    unique_errors_dict = {}
    for error in errors:
        identifier = (error["file"], error["line"], error["message"])
        if identifier not in unique_errors_dict:
            unique_errors_dict[identifier] = error
    
    unique_errors = list(unique_errors_dict.values())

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


def run_maven_compile(project_root: str):
    
    gt_info_file = os.path.join(project_root, "__GT_info.json")
    root_path = ""
    
    if os.path.exists(gt_info_file):
        try:
            with open(gt_info_file, 'r', encoding='utf-8') as f:
                gt_info = json.load(f)
            
            root_path = gt_info.get("root_path", "")
                
        except (json.JSONDecodeError, Exception) as e:
            pass
    
    if root_path:
        exec_dir = os.path.join(project_root, root_path)
        pass
    else:
        exec_dir = project_root
        pass
    
    maven_cmd = ["mvn", "clean", "compile", "-DskipTests"]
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
        logger.error("Maven compilation timeout (30 minutes)")
        return False, "Maven compilation timeout (30 minutes)"
    except subprocess.CalledProcessError as e:
        logger.error(f"Maven compilation error - {e}")
        return False, f"Maven compilation error: {e}"
    except Exception as e:
        logger.error(f"Error executing Maven compilation - {e}")
        return False, f"Error executing Maven compilation: {e}"


def save_build_result(project_root: str, build_output: str, is_success: bool):
    """Save compilation result to __cache/__build_result.txt"""
    cache_dir = os.path.join(project_root, "__cache")
    os.makedirs(cache_dir, exist_ok=True)
    
    build_result_file = os.path.join(cache_dir, "__build_result.txt")
    
    try:
        with open(build_result_file, 'w', encoding='utf-8') as f:
            if is_success:
                f.write("BUILD SUCCESS")
                logger.info("Build successful! Result saved to __cache/__build_result.txt")
            else:
                f.write(build_output)
                logger.info("Build failed or has warnings, full result saved to __cache/__build_result.txt")
    except Exception as e:
        logger.error(f"Error saving build result - {e}")


def _perform_single_replacement(content: str, old_str: str, new_str: str, replace_all: bool = False) -> tuple[bool, str, str]:
    # Check if old_str exists
    if old_str not in content:
        return False, content, "old_str not found"

    # Check uniqueness if replace_all is False
    if not replace_all and content.count(old_str) > 1:
        return False, content, "old_str not unique"

    # Perform replacement
    new_content = content.replace(old_str, new_str)
    return True, new_content, ""


@mcp.tool()
async def javaFileEditor(path: str, old_str: str, new_str: str, replace_all: bool = False) -> str:
    """
    A tool to edit a single java files by performing exact string replacements in the file.
    Notes for using the `javaFileEditor` tool:
    * The `path` parameter should be the relative path of the java file.
    * The `old_str` parameter should match EXACTLY one or more consecutive lines from the original file. Be mindful of whitespaces and indentation!
    * If the `old_str` parameter is not unique in the file, the replacement will not be performed. Make sure to include enough context in `old_str` to make it unique
    * The `new_str` parameter should contain the edited lines that should replace the `old_str`
    * The `replace_all` parameter (default: False) controls replacement behavior:
        - If False: requires `old_str` to be unique in the file (returns error if not unique)
        - If True: replaces all occurrences of `old_str` in the file. This parameter is very useful if you want to rename a variable, method, or class.
    * If a java file has multiple places that need to be modified, prefer using `javaFileMultiEditor` for efficiency

    Returns:
        str: The result of the editing. If the editing is successful, return "SUCCESS". If the editing is failed, the replacement will not be performed, and will return the reason of the failure. Return "path not found" if there is no existed java file at the `path` parameter, return "old_str not found" if the `old_str` parameter is not found in the file, return "old_str not unique" if the `old_str` parameter is not unique in the file, or return "modify failure" if the tool fails to execute.
    """
    global proj_abs_path
    java_file_path = os.path.join(proj_abs_path, path)

    try:
        if not os.path.exists(java_file_path):
            return "path not found"

        with open(java_file_path, 'r', encoding='utf-8') as f:
            content = f.read()

        success, new_content, error_code = _perform_single_replacement(content, old_str, new_str, replace_all)

        if not success:
            return error_code

        with open(java_file_path, 'w', encoding='utf-8') as f:
            f.write(new_content)

        return "SUCCESS"

    except Exception as e:
        logger.error(f"Error in javaFileEditor: {e}")
        return "modify failure"


@mcp.tool()
async def javaFileMultiEditor(path: str, old_new_str_list: list) -> str:
    """
    A tool for making multiple edits to a single java file in one operation. It is built on top of the `javaFileEditor` tool and allows you to perform multiple find-and-replace operations efficiently. Prefer this tool over the `javaFileEditor` tool when you need to make multiple edits to the same file.

    Args:
        path (str): The relative path of the java file.
        old_new_str_list (list): A list of dictionaries, each containing:
            - 'old_str' (str, required): The text to replace (must match the file contents exactly, including all whitespace and indentation).
            - 'new_str' (str, required): The edited text to replace the old_string. 
            - 'replace_all' (bool, optional): If True, replace all occurrences; if False (default), require uniqueness. This is useful for renaming variables, methods, or classes.
            Example: [
                {'old_str': 'oldMethodName', 'new_str': 'newMethodName', 'replace_all': True},
                {'old_str': 'old code block', 'new_str': 'new code block'}
            ]

    Returns:
        str: The result of the editing operation.
            - "SUCCESS": All replacements were successful
            - Error message: If any replacement fails, returns detailed error information including:
                - Which replacement failed (by index)
                - The reason for failure
                - No file modifications are made if any replacement fails

    IMPORTANT:
        - All edits are applied in sequence, in the order they are provided
        - Each edit operates on the result of the previous edit
        - All edits must be valid for the operation to succeed - if any edit fails, none will be applied
        - This tool is ideal when you need to make several changes to different parts of the same file
    
    REQUIREMENTS:
    1. All edits follow the same requirements as the single `javaFileEditor` tool
    2. The edits are atomic - either all succeed or none are applied
    3. Plan your edits carefully to avoid conflicts between sequential operations
    4. Since edits are applied in sequence, ensure that earlier edits don't affect the text that later edits are trying to find
    5. When making edits:
        - Ensure all edits result in idiomatic, correct code. 
        - Do not leave the code in a broken state
        - When deleting or modifying code blocks, you must strictly ensure that all opening and closing delimiters (`(`, `)`, `{`, `}`, `[`, `]`) are properly matched or removed in pairs. **NEVER** delete an opening delimiter (e.g., `{` or `(`) and leave its corresponding closing delimiter (e.g., `}` or `)`) orphaned in the output. If you remove a statement, block, or function, confirm that both the start and end of its structural boundary are correctly handled.
    """
    global proj_abs_path
    java_file_path = os.path.join(proj_abs_path, path)

    try:
        if not os.path.exists(java_file_path):
            return "path not found"

        with open(java_file_path, 'r', encoding='utf-8') as f:
            content = f.read()

        current_content = content

        for index, replacement in enumerate(old_new_str_list):
            if not isinstance(replacement, dict):
                return f"Error in replacement #{index + 1}: replacement must be a dictionary"

            if 'old_str' not in replacement or 'new_str' not in replacement:
                return f"Error in replacement #{index + 1}: missing 'old_str' or 'new_str' key"

            old_str = replacement['old_str']
            new_str = replacement['new_str']
            replace_all = replacement.get('replace_all', False)

            success, new_content, error_code = _perform_single_replacement(
                current_content, old_str, new_str, replace_all
            )

            if not success:
                return f"Error in replacement #{index + 1}: {error_code}"

            current_content = new_content

        # Write back to file after all replacements succeed
        with open(java_file_path, 'w', encoding='utf-8') as f:
            f.write(current_content)

        return "SUCCESS"

    except Exception as e:
        logger.error(f"Error in javaFileMultiEditor: {e}")
        return "modify failure"


def extract_file_specific_errors(compilation_errors: str, target_file: str) -> str:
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


def save_compilation_info(proj_abs_path: str, target_file: str, error_info: str):
    """Save compilation error information to __cache folder"""
    try:
        # Ensure __cache folder exists
        cache_dir = os.path.join(proj_abs_path, "__cache")
        os.makedirs(cache_dir, exist_ok=True)
        
        # Extract file name (without path)
        file_name = os.path.basename(target_file)
        cache_file = os.path.join(cache_dir, f"__zFileCompInfo_{file_name}.txt")
        
        # Write compilation error information
        with open(cache_file, 'w', encoding='utf-8') as f:
            f.write(error_info)
            
        logger.info(f"Compilation error info saved to {cache_file}")
        
    except Exception as e:
        logger.error(f"Error saving compilation error info - {e}")


def save_verification_result(proj_abs_path: str, target_file: str, verification_result: str):
    """Save verification result to __cache folder"""
    try:
        # Ensure __cache folder exists
        cache_dir = os.path.join(proj_abs_path, "__cache")
        os.makedirs(cache_dir, exist_ok=True)
        
        # Extract file name (without path)
        file_name = os.path.basename(target_file)
        cache_file = os.path.join(cache_dir, f"__zFileVeriResult_{file_name}.txt")
        
        # Write verification result
        with open(cache_file, 'w', encoding='utf-8') as f:
            f.write(verification_result)
            
        logger.info(f"Verification result saved to {cache_file}")
        
    except Exception as e:
        logger.error(f"Error saving verification result - {e}")


def save_verifier_token_usage(project_root: str, target_file: str, token_usage: dict):
    """Save verifier token usage to __cache/verifier_token_usage.jsonl"""
    try:
        cache_dir = os.path.join(project_root, "__cache")
        os.makedirs(cache_dir, exist_ok=True)
        
        token_file = os.path.join(cache_dir, "verifier_token_usage.jsonl")
        
        record = {
            "file": target_file,
            "timestamp": datetime.datetime.now().isoformat(),
            "input_tokens": token_usage.get("prompt_tokens", 0),
            "output_tokens": token_usage.get("completion_tokens", 0),
            "total_tokens": token_usage.get("total_tokens", 0)
        }
        
        with open(token_file, 'a', encoding='utf-8') as f:
            f.write(json.dumps(record) + "\n")
            
    except Exception as e:
        logger.error(f"Error saving verifier token usage - {e}")


async def llm_evaluator(proj_abs_path: str, target_file: str) -> dict:
    def parse_llm_response(response_content: str) -> dict:
        """Parse LLM response and extract structured data."""
        import re

        # Extract Analysis
        analysis_match = re.search(r'<Analysis>(.*?)</Analysis>', response_content, re.DOTALL)
        if not analysis_match:
            raise ValueError("Analysis tag not found in LLM response")
        analysis = analysis_match.group(1).strip()

        # Extract Verdict
        verdict_match = re.search(r'<Verdict>(.*?)</Verdict>', response_content, re.DOTALL)
        if not verdict_match:
            raise ValueError("Verdict tag not found in LLM response")
        verdict = verdict_match.group(1).strip()

        # Validate verdict
        if "MIGRATION SUCCESS" not in verdict and "MIGRATION FAILURE" not in verdict:
            raise ValueError(f"Invalid verdict format: {verdict}")

        # Extract Feedback
        feedback = None
        feedback_match = re.search(r'<Feedback>(.*?)</Feedback>', response_content, re.DOTALL)
        if feedback_match:
            feedback_content = feedback_match.group(1).strip()
            if feedback_content.lower() != "no feedback needed.":
                feedback = feedback_content

        # Determine status
        status = "success" if "MIGRATION SUCCESS" in verdict else "failure"

        return {
            "status": status,
            "analysis": analysis,
            "verdict": verdict,
            "feedback": feedback
        }

    try:
        # Load environment variables
        load_dotenv()

        # Load LLM configuration
        llm_config_file = os.path.join(os.path.dirname(__file__), "llm_config.json")
        try:
            with open(llm_config_file, 'r', encoding='utf-8') as f:
                llm_config = json.load(f)
        except Exception as e:
            logger.error(f"Failed to load LLM config file {llm_config_file} - {e}")
            return {
                "status": "error",
                "error_message": f"Failed to load LLM configuration - {e}"
            }

        # Initialize LLM
        llm = ChatOpenAI(
            model=llm_config.get("model", "error"),
            temperature=llm_config.get("temperature", 0),
            openai_api_base=llm_config.get("openai_api_base", ""),
            openai_api_key=os.getenv(llm_config.get("api_key_env", ""), "")
        )
        
        gt_info_file = os.path.join(proj_abs_path, "__GT_info.json")
        try:
            with open(gt_info_file, 'r', encoding='utf-8') as f:
                gt_info = json.load(f)
        except Exception as e:
            logger.error(f"Failed to read GT info file {gt_info_file} - {e}")
            return {
                "status": "error",
                "error_message": f"Failed to read library information - {e}"
            }

        original_library_list = gt_info.get("original_library_list", [])
        target_library_list = gt_info.get("target_library_list", [])

        # Format library lists for prompt
        formatted_original_libs = "\n".join([f"  - {lib}" for lib in original_library_list])
        formatted_target_libs = "\n".join([f"  - {lib}" for lib in target_library_list])

        before_file_path = os.path.join(proj_abs_path, target_file + ".bak")
        try:
            with open(before_file_path, 'r', encoding='utf-8') as f:
                code_before = f.read()
        except Exception as e:
            logger.error(f"Failed to read original code file {before_file_path} - {e}")
            return {
                "status": "error",
                "error_message": f"Failed to read original code - {e}"
            }

        after_file_path = os.path.join(proj_abs_path, target_file)
        try:
            with open(after_file_path, 'r', encoding='utf-8') as f:
                code_after = f.read()
        except Exception as e:
            logger.error(f"Failed to read migrated code file {after_file_path} - {e}")
            return {
                "status": "error",
                "error_message": f"Failed to read migrated code - {e}"
            }

        code_before_lines = code_before.splitlines(keepends=True)
        code_after_lines = code_after.splitlines(keepends=True)
        diff_lines = list(difflib.unified_diff(
            code_before_lines,
            code_after_lines,
            fromfile='before_migration',
            tofile='after_migration',
            lineterm=''
        ))
        code_diff = ''.join(diff_lines) if diff_lines else "No changes detected."

        target_api_docs = ""
        mapping_file = os.path.join(proj_abs_path, "__cache", "api_call_site_only_method_with_mapping.json")
        if os.path.exists(mapping_file):
            try:
                with open(mapping_file, 'r', encoding='utf-8') as f:
                    mapping_data = json.load(f)
                file_apis = mapping_data.get(target_file, [])
                if file_apis and isinstance(file_apis, list):
                    doc_lines = []
                    for api_entry in file_apis:
                        candidates = api_entry.get("mapping_apis", [])
                        if isinstance(candidates, list):
                            for item in candidates[:3]:
                                api_sign = item.get("ApiSign", "")
                                java_doc = item.get("JavaDoc", "")
                                if api_sign:
                                    doc_lines.append(f"- {api_sign}")
                                    if java_doc:
                                        doc_lines.append(f"  JavaDoc: {java_doc}")
                    if doc_lines:
                        target_api_docs = "\n".join(doc_lines)
            except Exception:
                pass
        
        if not target_api_docs:
            target_api_docs = "No target library API documents available."

        prompt = f"""<Task>
Validate the correctness of library migration from original to target libraries.
</Task>

<Context>
Original Library(s):
{formatted_original_libs}

Target Library(s):
{formatted_target_libs}
</Context>

<Code Before Migration>
{code_before}
</Code Before Migration>

<Migration Change>
```diff
{code_diff}
```
</Migration Change>

<Target Library API Documents>
{target_api_docs}
</Target Library API Documents>

<Validation Criteria>
1. **Complete Removal**: All original library API calls must be migrated.
2. **Correct Usage**: Target library APIs should properly replace original functionality and be correctly used. When multiple target libraries are provided, check if they are used appropriately based on the migration requirements. Absence of a target library's usage should be examined to determine if it indicates incomplete migration or if that library is genuinely not needed for the specific code being migrated. Note that some target libraries may serve as auxiliary tools for preprocessing, format conversion, or parameter preparation rather than implementing core functionality directly.
3. **Functional Equivalence**: Core logic must be preserved. API adaptations are expected due to different API designs between libraries. The APIs of the original and target libraries may have largely the same functionality, but differences may exist, such as different input/output formats, or the new API not fully implementing the original functionality. In such cases, additional APIs are needed to align input/output, complete functionality, etc.
</Validation Criteria>

<Instructions>
**Step 1 - Change Analysis**: Analyze code changes (diff) and target library API documents to understand the migration changes.
**Step 2 - Verification**: Verify if the migration satisfies all validation criteria.
**Step 3 - Final Output**: Provide a verdict (SUCCESS / FAILURE), and actionable feedback for failures.
</Instructions>

<Important Notes>
- Library migration inherently involves code changes due to different API designs - this is normal and expected.
- Focus on whether the core INTENT and FUNCTIONALITY are preserved. Implementation details may differ as long as the end result is functionally equivalent.
- Only flag issues that clearly indicate incomplete or incorrect migration (e.g., original library still being used, functionality completely broken).
- In most cases, functionality originally implemented using the original library must be implemented using the target maven library, and cannot be implemented using Java internal libraries or other third-party libraries. Note that in some cases the target library API cannot fully implement the original functionality; in such cases, it can be implemented using Java internal libraries, but it is essential to prioritize using the target library API.
- In some cases, it is acceptable to simply remove Original Library code without replacing it with Target Maven Library code, if that functionality is no longer needed.
- Changes to calls involving classes, methods, or interfaces defined in other files within the same project should be assumed correct, as those files may have also been migrated and are outside the scope of this evaluation.
</Important Notes>

<Output Format>
You MUST output in the following format:

<Analysis>
[Your detailed analysis examining each evaluation criterion]
</Analysis>

<Verdict>
[Write exactly one of: MIGRATION SUCCESS or MIGRATION FAILURE]
</Verdict>

<Feedback>
[If MIGRATION FAILURE: list the specific issues found and provide actionable suggestions for fixing them]
[If MIGRATION SUCCESS: write "No feedback needed."]
</Feedback>
</Output Format>

<Output Examples>
Example 1 (Success):
<Analysis>
The migration has been completed correctly. All Jettison library imports have been removed and replaced with org.json equivalents. The code now uses org.json.JSONObject and org.json.JSONArray for JSON operations. The core functionality of parsing and generating JSON data remains intact, with the same input/output behavior preserved.
</Analysis>

<Verdict>
MIGRATION SUCCESS
</Verdict>

<Feedback>
No feedback needed.
</Feedback>

Example 2 (Failure):
<Analysis>
The migration is incomplete. While some parts of the code have been migrated to use org.json, there are still references to the original Jettison library. Specifically, the import statement "import org.codehaus.jettison.json.JSONObject" is still present, and the method parseData() continues to use Jettison's JSONObject class instead of the target library.
</Analysis>

<Verdict>
MIGRATION FAILURE
</Verdict>

<Feedback>
The migration is incomplete because the original library (Jettison) is still being used in the code.
Problem 1: The import statement "import org.codehaus.jettison.json.JSONObject" still exists and needs to be removed.
Problem 2: In the parseData() method, the code "JSONObject obj = new JSONObject(jsonString)" is still using Jettison's JSONObject. This should be replaced with the org.json library equivalent.
The migration cannot be considered complete until all references to the original library are removed.
</Feedback>
</Output Examples>"""
        
        from langchain_core.messages import HumanMessage
        import asyncio

        max_retries = 3
        for attempt in range(max_retries):
            try:
                # Call LLM
                response = await llm.ainvoke([HumanMessage(content=prompt)])

                # Try to parse the response
                parsed_result = parse_llm_response(response.content)

                # Save token usage if available
                if hasattr(response, 'response_metadata') and 'token_usage' in response.response_metadata:
                    save_verifier_token_usage(proj_abs_path, target_file, response.response_metadata['token_usage'])

                # Save the raw result for debugging
                save_verification_result(proj_abs_path, target_file, response.content)

                # Return parsed result
                return parsed_result

            except ValueError as e:
                # Parsing error - retry
                logger.warning(f"LLM response parsing failed (attempt {attempt + 1}/{max_retries}): {e}")
                if attempt < max_retries - 1:
                    await asyncio.sleep(2)  # Wait 2 seconds before retry
                    continue
                else:
                    logger.error(f"LLM response parsing failed after {max_retries} attempts: {e}")
                    return {
                        "status": "error",
                        "error_message": f"LLM response format invalid after {max_retries} attempts - {e}"
                    }

            except Exception as e:
                # Connection or other errors - retry
                error_msg = str(e).lower()
                if "connection" in error_msg or "timeout" in error_msg or "network" in error_msg:
                    logger.warning(f"LLM call failed with connection error (attempt {attempt + 1}/{max_retries}): {e}")
                    if attempt < max_retries - 1:
                        await asyncio.sleep(2)  # Wait 2 seconds before retry
                        continue
                    else:
                        logger.error(f"LLM call failed after {max_retries} attempts: {e}")
                        return {
                            "status": "error",
                            "error_message": f"LLM connection failed after {max_retries} attempts - {e}"
                        }
                else:
                    # Non-retryable error
                    logger.error(f"LLM call failed with non-retryable error: {e}")
                    return {
                        "status": "error",
                        "error_message": f"LLM call failed - {e}"
                    }

    except Exception as e:
        logger.error(f"Error in llm_evaluator: {e}")
        return {
            "status": "error",
            "error_message": str(e)
        }


async def exeComp(target_file: str) -> str:
    global proj_abs_path
    
    try:
        build_success, build_output = run_maven_compile(proj_abs_path)
        
        # Save build result
        save_build_result(proj_abs_path, build_output, build_success)
        
        if build_success:
            return "BUILD SUCCESS"
        else:
            # Parse and enhance compilation error information
            compilation_errors = parse_maven_build_errors(build_output, proj_abs_path)
            compilation_errors = enhance_compilation_errors_with_code(compilation_errors, proj_abs_path)
            
            # Extract compilation errors for specified file
            file_specific_errors = extract_file_specific_errors(compilation_errors, target_file)
            
            if file_specific_errors:
                # Save compilation error information to cache file
                save_compilation_info(proj_abs_path, target_file, file_specific_errors)
                return file_specific_errors
            else:
                # If target file has no compilation errors, return build success
                return "BUILD SUCCESS"
            
    except Exception as e:
        logger.error(f"Error in exeComp: {e}")
        return f"Compilation failed with error: {e}"


@mcp.tool()
async def verifyCode(target_file: str) -> str:
    """
    Verify code correctness for library migration by compiling and evaluating the migrated code.
    Return "VERIFICATION SUCCESS" if the migration is correct, otherwise return error details with complete file content.

    Args:
        target_file(str): The relative path of the java file to verify
    Returns:
        str: "VERIFICATION SUCCESS" if migration is verified as correct,
             "COMPILATION ERROR" with error details and complete file content if compilation fails,
             "COMPILATION SUCCESS but VERIFICATION ERROR" with evaluation feedback and complete file content if the migration has issues,
             "EVALUATION ERROR" if LLM evaluation fails after retries.
    """
    global proj_abs_path

    try:
        # Step 1: Execute compilation
        compilation_result = await exeComp(target_file)

        def get_complete_file_content(target_file: str) -> str:
            target_file_path = os.path.join(proj_abs_path, target_file)
            if os.path.exists(target_file_path):
                try:
                    with open(target_file_path, 'r', encoding='utf-8') as f:
                        return f.read()
                except Exception as e:
                    return f"[Failed to read file content: {e}]"
            else:
                return "[File not found]"

        if compilation_result == "BUILD SUCCESS":
            evaluation_result = await llm_evaluator(proj_abs_path, target_file)
            if evaluation_result["status"] == "error":
                error_msg = evaluation_result.get("error_message", "Unknown error")
                raise Exception(f"EVALUATION ERROR: {error_msg}")

            elif evaluation_result["status"] == "success":
                return "VERIFICATION SUCCESS"

            else:
                feedback = evaluation_result.get("feedback", "No specific feedback provided")
                file_content = get_complete_file_content(target_file)
                result = f"COMPILATION SUCCESS but VERIFICATION ERROR\n\n"
                result += f"Evaluation Feedback:\n{feedback}\n\n"
                result += f"{'='*60}\nComplete File Content:\n{'='*60}\n{file_content}"
                return result
        else:
            file_content = get_complete_file_content(target_file)
            result = f"COMPILATION ERROR\n\n{compilation_result}\n\n"
            result += f"{'='*60}\nComplete File Content:\n{'='*60}\n{file_content}"
            return result

    except Exception as e:
        logger.error(f"Error in verifyCode: {e}")
        return f"Verification failed with error: {e}"


if __name__ == "__main__":
    if len(sys.argv) < 2:
        print("usage: uv run mcp_tools.py <project_root_path>")
        sys.exit(1)
    proj_abs_path = sys.argv[1]
    if not os.path.isabs(proj_abs_path):
        proj_abs_path = os.path.abspath(proj_abs_path)
    mcp.run(transport="stdio")
