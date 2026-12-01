# Graphify Knowledge Graph Setup

This project uses [graphify](https://github.com/cognition-labs/graphify) to build a semantic knowledge graph for faster, more accurate AI-assisted development.

## Why Graphify?

- **154x token reduction** per query vs. sending full source code
- **Semantic reasoning** via local LLM (Ollama qwen2.5-coder:1.5B)
- **Zero API costs** — runs entirely locally
- **Faster Copilot responses** — focused subgraphs instead of full corpus analysis

## Quick Start

### 1. Install Dependencies (One-Time Setup)

**Windows:**

Install Ollama (desktop app):
```powershell
# Download and run from https://ollama.ai
# Then pull the recommended model:
ollama pull qwen2.5-coder:1.5B
```

Graphify is already installed globally. Verify:
```powershell
graphify --help
```

### 2. Build the Knowledge Graph

From the project root:

```powershell
.\scripts\graphify-extract.ps1
```

This runs extraction + clustering. First run takes 5-10 minutes; subsequent runs are incremental (only new files).

**Output:**
- `graphify-out/graph.json` — the semantic graph (locally generated)
- `graphify-out/GRAPH_REPORT.md` — architectural overview
- `graphify-out/graph.html` — interactive visualization (open in browser)

### 3. Query the Graph

```powershell
# Ask about system flows
graphify query "how does MIDI routing work" --budget 2000 --depth 3

# Explain a component
graphify explain "CanonicalRegistry"

# Find paths between concepts
graphify path "MidiServer" "WebSocket"

# Find most critical nodes
graphify god-nodes --top 10
```

## For VS Code Copilot Users

When you ask Copilot about how the system works:
1. Copilot reads `.copilot-instructions.md` and suggests using graphify
2. Run the graphify query suggested
3. Paste the output into Copilot chat
4. Copilot answers based on actual code relationships, not guesses

## Configuration

`.graphifyrc` controls:
```
query_budget=2000      # tokens per query (increase if output is truncated)
query_depth=3          # traversal hops from starting nodes
code_only=false        # include documentation in the graph
```

## After Code Changes

**Minor changes:** Just run `graphify update .` (fast, no LLM)

**Major refactors:** Run `.\scripts\graphify-extract.ps1` to rebuild with semantic reasoning

## What's NOT in Git

`graphify-out/` is in `.gitignore` because:
- Generated locally (3.7 MB, regenerates in minutes)
- Everyone on the team has the extraction script
- Saves repo space and avoids merge conflicts

Each developer builds their own local graph.

## Model Choices

Default: **qwen2.5-coder:1.5B** (5-10 min, good accuracy, low VRAM)

Alternatives:
- `qwen3:8b` — slower (15-30 min) but more thorough
- `qwen2.5-coder:7b` — middle ground

Change model:
```powershell
.\scripts\graphify-extract.ps1 -Model qwen3:8b
```

## Troubleshooting

**"Ollama is not reachable"**
- Start Ollama desktop app: `C:\Users\<user>\AppData\Local\Programs\Ollama\ollama app.exe`
- Or run `ollama serve` in a terminal

**"Extraction times out"**
- Restart Ollama
- Reduce token budget: `.\scripts\graphify-extract.ps1` with smaller `-TokenBudget` (default 24000)
- Use smaller model: `qwen2.5-coder:1.5B` (smaller = faster)

**"graph.json is huge / queries are slow"**
- Run `graphify cluster-only . --backend=ollama --model=qwen2.5-coder:1.5B` to regenerate report
- Reduce `query_depth` in `.graphifyrc` (default 3)

## References

- [Graphify GitHub](https://github.com/cognition-labs/graphify)
- [Ollama](https://ollama.ai)
- `.copilot-instructions.md` — instructions for VS Code Copilot
- `scripts/graphify-extract.ps1` — extraction script source
