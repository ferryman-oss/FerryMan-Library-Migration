# FerryMan: LLM-Driven Library Migration via API Mapping

This repository contains the source code/implementation for the paper **"FerryMan: LLM-Driven Library Migration via API Mapping"**. 

FerryMan presents an automated framework for migrating third-party libraries in Java projects. It combines static analysis with Large Language Models (LLMs) to ensure accurate and dependency-aware migration.

## Benchmark

See [https://github.com/ferryman-oss/Benchmark](https://github.com/ferryman-oss/Benchmark).

## Project Structure & Workflow

The migration process is organized into three distinct phases, corresponding to the folders in this repository:

1.  **Phase 1: Migration Dependency Graph Construction (`1_mdg`)**
    -   **Goal**: Construct the **Migration Dependency Graph (MDG)**.

2.  **Phase 2: Multi-Stage Retrieval-Augmented API Mapping (`2_mapping`)**
    -   **Goal**: Establish mappings between the original library APIs and the target library APIs.

3.  **Phase 3: LLM-Driven Iterative Library Migration (`3_migration`)**
    -   **Goal**: Apply the code transformation.

## Environment & Prerequisites

### Java Modules
-   **JDK**: Version 17
-   **Build System**: Maven
-   Dependencies are defined in the respective `pom.xml` files within the submodules.

### Python Modules
-   **Python**: Version 3.12
-   **Environment Management**: [uv](https://github.com/astral-sh/uv)
-   Dependencies and configuration are managed via `pyproject.toml`.

## Setup

Python environments are managed **per phase** (there is no root `pyproject.toml`). In each of `2_mapping/` and `3_migration/`:

```bash
cd 2_mapping   # or 3_migration
uv sync
```

For Phase 1 Java modules (JDK 17 + Maven):

```bash
cd 1_mdg/extract_locate_API
mvn package -DskipTests
```

Also configure:
- `1_mdg/extract_locate_API/ferryman-main/src/main/resources/application.properties` (library knowledge path, LLM settings)
- `3_migration/llm_config.json` and a `.env` with the API key referenced by `api_key_env` (for Phase 3)
- Client projects should follow the [Benchmark](https://github.com/ferryman-oss/Benchmark) layout (including `__GT_info.json`)

## How to Run

Run the three phases in order. Intermediate artifacts are written under the client project's `__cache/` directory.

**Phase 1 — MDG construction**

```bash
# Locate APIs / extract target library APIs
java -jar 1_mdg/extract_locate_API/ferryman-main/target/ferryman-main-1.0-SNAPSHOT.jar -p /path/to/client/project

# Topologically sort involved files (after Phase 1 cache is ready)
cd 1_mdg/parse_file_top_sort
mvn exec:java -Dexec.mainClass="se.libmig.ParseFileTopSort" -Dexec.args="/path/to/client/project"
```

**Phase 2 — API mapping**

```bash
cd 2_mapping
# Stage 1–2: BM25 + embedding retrieval / rerank (GPU recommended)
uv run python main.py -o <origin_api_list.json> -t <target_api_list.json>
# Stage 3: LLM rerank (requires API_KEY in env)
uv run python llm_rerank.py --api-name 4 --parameter 1 --return-type 4 --javadoc 1 --bm25 1.0 --embedding 2.0 --data-dir <data_dir>
```

**Phase 3 — Iterative migration**

```bash
cd 3_migration
uv run python main.py /path/to/client/project           # migrate
uv run python main.py /path/to/client/project restore   # restore from backups
```

## Results of a Case Study

![Results of a Case Study](example.png)
