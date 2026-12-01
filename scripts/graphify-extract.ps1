<#
.SYNOPSIS
    Runs graphify semantic extraction on this repo using the local Ollama model.
.DESCRIPTION
    Builds the code+docs knowledge graph (graphify-out/graph.json) using the
    AST extractor plus local Ollama LLM semantic reasoning. No API key needed;
    graphify talks to Ollama at http://localhost:11434.

    Requirements:
      - Ollama running (Ollama desktop app)
      - Model pulled: ollama pull qwen2.5-coder:1.5B (fast, works well for extraction)
      - Alternative: qwen3:8b or qwen2.5-coder:7b (slower but more accurate)
      - openai package installed into graphify's uv venv (one-time setup):
          uv pip install openai --python "$env:APPDATA\uv\tools\graphifyy\Scripts\python.exe"

    Performance notes:
      - qwen2.5-coder:1.5B: ~5-10 min for YamahaMixerControl (recommended)
      - qwen3:8b: ~15-30 min, but may timeout (use if 1.5B lacks accuracy)
      - AST cache (graphify-out/cache) makes reruns fast (adds only new files)

    After extraction: run with -Cluster flag or manually run:
      graphify cluster-only . --backend=ollama --model=qwen2.5-coder:1.5B
    to label communities and generate GRAPH_REPORT.md.

.EXAMPLE
    .\scripts\graphify-extract.ps1
    .\scripts\graphify-extract.ps1 -Model qwen3:8b          # slower but more thorough
    .\scripts\graphify-extract.ps1 -Deep                    # aggressive INFERRED edges
    .\scripts\graphify-extract.ps1 -Force                   # full re-scan, ignore cache
    .\scripts\graphify-extract.ps1 -Cluster                 # extract + cluster in one go
#>
param(
    [string]$Model = "qwen2.5-coder:1.5B",  # fast, works well; alt: qwen3:8b
    [string]$Path = "G:\ADATABackup\YamahaMixerControl",
    [int]$TokenBudget = 24000,              # per-chunk cap for semantic reasoning
    [switch]$Deep,                          # --mode deep: aggressive INFERRED edge inference
    [switch]$Force,                         # full re-scan, skip incremental/cache gates
    [switch]$Cluster                        # run cluster-only after extraction
)

$ErrorActionPreference = "Stop"

# Suppress the harmless OLLAMA_API_KEY warning (Ollama needs no key).
if (-not $env:OLLAMA_API_KEY) { $env:OLLAMA_API_KEY = "local" }

# Sanity check: Ollama up?
try {
    $null = Invoke-WebRequest -UseBasicParsing -TimeoutSec 5 http://localhost:11434/api/tags
} catch {
    Write-Error "Ollama is not reachable at http://localhost:11434. Start it and retry."
    exit 1
}

$graphify = (Get-Command graphify -ErrorAction SilentlyContinue).Source
if (-not $graphify) {
    Write-Error "graphify not on PATH (expected C:\Users\ethan\.local\bin\graphify.exe)."
    exit 1
}

$args = @("extract", $Path, "--backend", "ollama", "--model", $Model,
          "--token-budget", $TokenBudget, "--api-timeout", "1200", "--max-concurrency", "1")
if ($Deep)  { $args += @("--mode", "deep") }
if ($Force) { $args += "--force" }

Write-Host ">> graphify $($args -join ' ')" -ForegroundColor Cyan
Write-Host "Using model: $Model | Token budget: $TokenBudget | Timeout: 1200s | Concurrency: 1" -ForegroundColor DarkGray
Write-Host "This may take 5-30 minutes depending on model size. Progress will appear below:" -ForegroundColor DarkGray
Write-Host ""

$start = Get-Date
& $graphify @args
$extractCode = $LASTEXITCODE

$elapsed = (Get-Date) - $start

if ($extractCode -eq 0) {
    Write-Host ""
    Write-Host "✓ Extraction complete in $($elapsed.TotalMinutes.ToString('F1')) minutes" -ForegroundColor Green
    if (Test-Path "$Path\graphify-out\graph.json") {
        $g = Get-Content "$Path\graphify-out\graph.json" -Raw | ConvertFrom-Json
        Write-Host "  Graph: $($g.nodes.Count) nodes, $($g.edges.Count) edges, $($g.communities.Count) communities" -ForegroundColor Green
        Write-Host ""
        
        if ($Cluster) {
            Write-Host ">> Clustering and labeling communities..." -ForegroundColor Cyan
            $clusterStart = Get-Date
            graphify cluster-only $Path --backend=ollama --model=$Model
            $clusterElapsed = (Get-Date) - $clusterStart
            Write-Host "✓ Clustering complete in $($clusterElapsed.TotalMinutes.ToString('F1')) minutes" -ForegroundColor Green
            Write-Host ""
            Write-Host "✓ Graph ready! Start using it:" -ForegroundColor Green
            Write-Host "  graphify query `"how does X work`" --budget 2000 --depth 3" -ForegroundColor Yellow
            Write-Host "  graphify explain `"CanonicalRegistry`"" -ForegroundColor Yellow
            Write-Host "  graphify path `"MidiServer`" `"WebSocket`"" -ForegroundColor Yellow
        } else {
            Write-Host "Next: Run clustering to label communities and generate report:" -ForegroundColor Yellow
            Write-Host "  graphify cluster-only . --backend=ollama --model=$Model" -ForegroundColor Yellow
        }
    }
} else {
    Write-Host ""
    Write-Host "✗ Extraction failed (exit code: $extractCode)" -ForegroundColor Red
    exit $extractCode
}
