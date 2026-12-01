# Copilot Instructions for YamahaMixerControl

## Context: Use Graphify Knowledge Graph

This project has a semantic knowledge graph built with graphify (3775 nodes, 11905 edges).

**When answering questions about how the system works, architecture, or cross-module interactions:**

1. **First, acknowledge the question identifies a topic** (e.g., "authentication", "MIDI input", "WebSocket")
2. **Ask yourself: "Is this a graph query question?"** Does it ask about relationships, flow, or integration?
3. **If yes, tell the user to run:**
   ```
   graphify query "your specific question" --budget 2000 --depth 3
   ```
   This gives you a focused subgraph with ~1600 tokens instead of the full 250k-token corpus.

4. **If the user provides graphify output**, use it as the source of truth. It is extracted from actual code.

## Key Architectural Concepts (from graph analysis)

### Core Communities
- **Sysex Mapping** - MIDI device-specific configuration, protocol encoding/decoding
- **MIDI Ingress Listener** - Hardware MIDI input reception, device polling
- **Context Discovery** - Runtime device capabilities, control discovery
- **UI Model** - WebSocket-based reactive view state, synchronization
- **Rehydration/Liveness** - Reconnection, device monitoring

### God Nodes (Most Connected)
- `CanonicalRegistry` - central symbol table of all mixer controls
- `ControlInstance` - individual control state and behavior
- `SysexMapping` - device protocol definitions
- `MidiIOManager` - hardware device lifecycle

### Common Questions
- "How does X connect to Y?" => `graphify path X Y`
- "What components are related to X?" => `graphify explain X`
- "What are the most critical pieces?" => `graphify god-nodes --top 10`
- "How does the system handle Z?" => `graphify query "Z flow" --budget 2000`

## How to Use Graphify CLI

**Setup** (one-time, already done):
```powershell
# Windows terminal, project root:
.\scripts\graphify-extract.ps1
```

**Queries** (zero API cost, runs locally on Ollama):
```powershell
graphify query "how does MIDI routing work" --budget 2000 --depth 3
graphify explain "MidiInputReceiver"
graphify path "MidiServer" "WebSocket"
graphify god-nodes
```

**When you get stuck on code review or refactoring**, share the graphify output with the user instead of re-explaining structure.

## What NOT to Do

- Do not guess about cross-module interactions. Query the graph instead.
- Do not send the entire source tree. Use graphify subgraphs.
- Do not re-explain architecture. Link to GRAPH_REPORT.md in graphify-out/.

## References

- **Report**: `graphify-out/GRAPH_REPORT.md` (communities, hubs, surprises, isolated nodes)
- **Graph**: `graphify-out/graph.json` (raw, queryable by graphify CLI)
- **Visualization**: `graphify-out/graph.html` (interactive, opens in browser)
- **Extraction Script**: `scripts/graphify-extract.ps1` (re-extract after major refactors)
