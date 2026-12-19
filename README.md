# ReAgent | [![CI](https://github.com/Rurutia1027/ReAgent/actions/workflows/ci.yml/badge.svg)](https://github.com/Rurutia1027/ReAgent/actions/workflows/ci.yml)

A vertical-slice rewrite practice project based on [nageoffer/ragent](https://github.com/nageoffer/ragent).

## Modules and packages

| Module       | Root package                                                     | Notes                          |
|--------------|------------------------------------------------------------------|--------------------------------|
| `framework`  | `com.nageoffer.ai.reagent.framework.*`                           | Foundation (fill first)        |
| `infra-ai`   | `com.nageoffer.ai.reagent.infra.*`                               | Chat / Embedding / Rerank      |
| `system`     | `com.nageoffer.ai.reagent.user.*`                                | User auth                      |
| `rag`        | `com.nageoffer.ai.reagent.rag.*` / `knowledge.*` / `ingestion.*` | Q&A, knowledge base, ingestion |
| `agent`      | `com.nageoffer.ai.reagent.agent.*`                               | **Phase A main chain**         |
| `bootstrap`  | `com.nageoffer.ai.reagent`                                       | Startup class and config only  |
| `mcp-server` | `com.nageoffer.ai.reagent.mcp`                                   | Standalone MCP (later)         |

Suggested order: `framework` → Agent chat main chain (A) → ingestion (B) → retrieval tool (C) → side paths.

## Build

```bash
./mvnw -DskipTests compile
# or if Maven is installed locally:
mvn -DskipTests compile
```
