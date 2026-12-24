# AGENTS.md — ModularNuclear

> [!NOTE]
> Monorepo-wide Minecraft/GTNH rules (`mc-fleet`, GTNH tracks, clean test worlds, standup, and workspace skills) live in `../../AGENTS.md` and `../../.agents/skills/`.  If you opened this repository directly as a standalone workspace, read `../../AGENTS.md` before running tests or deployments.

---

## 1. Which GTNH versions ModularNuclear runs on

ModularNuclear development focuses chiefly on the GTNH 2.10 dailies, while one jar from `main` must also run on GTNH 2.9.3 or later for playtesters.  There is no stable branch.  `make link-check` (from `nh-dev` root) checks, in seconds and without a game, that the jar links against both packs' mods (Note [Link checks against a pack] in `../../tools/linkcheck/check.py`).  Before a playtest build, run the in-world suites on the release too: `run_all_inworld_tests.py --gtnh 2.9.3` with `MCFLEET_MOD_OVERRIDE_MODULARNUCLEAR` set to the new jar.

- Code that exists only for a version older than our daily (a shim, a reflective lookup, an optional mixin) gets an issue on `mgomezch/ModularNuclear`, labelled `at release`, to remove it when the mod integrates into GTNH.  Open it in the same change, and cite it at each site: `// Compat: GTNH 2.9.3, mgomezch/ModularNuclear#N`.
- So does a mixin into GregTech or another GTNH mod, to replace it with a change in that mod if our code joins it: `// At integration into GT5-Unofficial: mgomezch/ModularNuclear#N`.  #44 to #47 are the current ones.
- When an in-world test turns up something fragile, pin it with a unit test as well, so a regression doesn't wait for the in-world suite.

---

## 2. Simulator webapp architecture & dynamic presets

### Architecture
- **Engine**: The core simulation math and physics in `StandaloneNuclearGrid.java` is compiled directly into WebAssembly using **TeaVM** (`0.10.2`).
  - TeaVM compiles Java 8 bytecode.  The Gradle build uses `jvmdowngrader` (`downgradeMainClasses`) to convert modern Java classes to Java 8 bytecode before passing to TeaVM.
  - TeaVM produces `nuclear-sim.wasm` and `nuclear-sim.wasm-runtime.js`.
- **Client bridge**: `nuclear-sim-bridge.js` exposes the WASM exports (`initGrid`, `loadLayout`, `setTile`, `setTurbine`, `stepTicks`, etc.) to the browser.
- **Frontend**: `NuclearSimulationWebServer.java` serves as the single source of truth for the HTML template, embedding UI styles, 5-tab diagnostics, responsive viewport zoom, and controls.

### Dynamic calibration preset embedding
The simulator **never requires hardcoded HTML option strings** for calibration results:
1. Running `python3 tools/nuclear_unified_runner.py --preset-ceiling --calibrate-both` (from `nh-dev` root) outputs the latest peak configurations into:
   - `tools/nuclear_ceiling_best.json`
   - `tools/nuclear_calibrated_params.json`
2. During `:exportStaticDist` (or `make sim-build`), `NuclearSimulationWebServer` reads `tools/nuclear_ceiling_best.json` via `--presets` and embeds it directly into the HTML document:
   ```javascript
   window.__CEILING_PRESETS__ = [ /* JSON array from nuclear_ceiling_best.json */ ];
   ```
3. On browser load, `initCeilingPresets()` reads `window.__CEILING_PRESETS__`:
   - Dynamically populates the `<optgroup id="ceiling-presets-optgroup">` dropdown with formatted names, power ratings (e.g. `5.08M EU/t`), and amperage.
   - Populates `window.__CEILING_PRESETS_MAP__`.
4. When selected, `loadPreset(name)` reads the entry, automatically resizes the grid via `wasmSim.initGrid(w, h, pipeTier)`, loads the tile layout string via `wasmSim.loadLayout(layout)`, and configures the optimal turbine (`wasmSim.setTurbine(...)`).

---

## 3. Simulator & release commands

Run these from the `nh-dev` monorepo root (`/home/mgomezch/stuff/dev/nh-dev`):

```bash
# Full end-to-end build, test, deploy to staging, and git push:
make sim-all

# Build WebAssembly and export static distribution:
make sim-build

# Run simulator test suite:
make sim-test

# Deploy to local Maderita hosting (https://nuclear.maderita.mgomez.ch/ and /staging/):
make sim-deploy-maderita

# Deploy to GitHub Pages Staging (https://mgomezch.github.io/ModularNuclear/staging/):
make sim-deploy-staging

# Deploy to GitHub Pages Production (https://mgomezch.github.io/ModularNuclear/):
make sim-deploy-prod

# Deploy to local Maderita and GitHub Pages Staging:
make sim-deploy

# Push all mod and root repository commits to github + forgejo:
make sim-push

# Run nuclear ceiling exploration & calibration:
make sim-calibrate
```

---

## 4. Hosting & deployment endpoints

- **Local Maderita URL**: `https://nuclear.maderita.mgomez.ch/` (and `/staging/`)
  - Host directory: `/home/mgomezch/.local/share/modular-nuclear/dist` (and `.../staging`)
  - Handled by: Rootless Caddy container mapping the directory to `/var/www/nuclear-sim`.
  - Verification: `curl -I --resolve nuclear.maderita.mgomez.ch:443:127.0.0.1 https://nuclear.maderita.mgomez.ch/`
- **GitHub Pages Production**: `https://mgomezch.github.io/ModularNuclear/`
  - Target repository: `mgomezch/ModularNuclear` (branch `gh-pages`, root `/`).
  - Automated via: GitHub Actions on release tags (`v*`) or local `make sim-deploy-prod`.
- **GitHub Pages Staging**: `https://mgomezch.github.io/ModularNuclear/staging/`
  - Target repository: `mgomezch/ModularNuclear` (branch `gh-pages`, path `/staging/`).
  - Automated via: GitHub Actions on push to `main` or local `make sim-deploy-staging`.
