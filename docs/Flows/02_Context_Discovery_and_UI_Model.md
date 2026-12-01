# Flow 2: Context Discovery and the UI Model

Source hubs: `MidiControl/ContextModel/ContextDiscoveryEngine.java`,
`MidiControl/UserInterface/UiModelFactory.java`.

## Step 1 — Discover contexts

`ContextDiscoveryEngine.discoverContexts()` runs a fixed chain of
`ContextDiscoverer`s over the registry, each contributing a family of contexts:

| Discoverer | Produces |
|---|---|
| `ChannelContextDiscoverer` | input/stereo channel contexts |
| `NameContextDiscoverer` | name/label contexts (pairs with `ChannelNameCodec`) |
| `BusContextDiscoverer` | MIX / AUX / MATRIX / STEREO buses |
| `OutputContextDiscoverer` | outputs (DIRECT, DIGITAL2TR, inserts, GEQ...) |
| `MuteContextDiscoverer` | mute group contexts |
| `MonitorContextDiscoverer` | monitor contexts |
| `DcaContextDiscoverer` | DCA groups |

A `Context` is identified like `input.4`, `mix.3`, `dca.2`, and carries a
`ContextType` (CHANNEL, BUS, DCA, MATRIX, MONITOR, BANK, MIX...).

## Step 2 — Organize into banks

`BankCatalog` + `BankFilter` group contexts into the bank layout the UI navigates
(`BankContext`). A bank filter can select by ID prefix, numeric index, and context
type — `ContextDiscoveryEngine.matchesFilters(ctx, bankCtx)` implements that match.
`UiBankFactory` materializes bank pages on the client side.

## Step 3 — Build the UI model for one context

When a client opens a context (subscription, page navigation, or initial load),
`MidiServer`/`UiModelService` delegates to `UiModelFactory.buildUiModel(contextId, suffix)`:

1. `UiContextIndex.getContext(contextId)` — resolve the `Context`.
2. `ViewBuilder.build(ctx, registry, suffix)` — the `ViewRegistry` picks the
   appropriate builder (strip view, channel detail, sends-on-fader, mix/bus,
   system controls) which walks the registry's controls for that context and
   produces `ViewControl`s (type FADER, KNOB, BUTTON, METER, LABEL, ...).
3. Each control's canonical ID is registered back into `UiContextIndex` so
   inbound value updates can be routed to the right page
   (`contextIndex.register(vc.canonicalId, contextId)`).
4. `DTOMapper.toDto(ctx, controls)` — the `UiModelDTO` shipped to the browser.

The frontend (`control-renderer.js`, `strip-renderer.js`,
`channel-detail-renderer.js`, `channel-detail-visualizations.js`, `eq.js`,
`patch-matrix.js`) renders `UiModelDTO` and applies subsequent
`ControlUpdateDTO` updates to the already-rendered controls.

## Notes for maintainers

- The graph flagged `MidiServer → UiModelFactory → ViewBuilder/CanonicalRegistry/DTOMapper`
  as a cross-community bridge; changes to `ViewControl` ripple into every view
  builder and the JS renderers.
- `Context` (105 edges) and `BankFilter`/`BankCatalog` are the extension points
  for adding a new navigable surface; a new surface means a new
  `ContextDiscoverer` plus (usually) a `ViewBuilder`.
