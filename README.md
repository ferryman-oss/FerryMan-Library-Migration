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

To set up the Python environment using `uv`:

```bash
uv sync
```

## Results of a Case Study

![Results of a Case Study](example.png)
