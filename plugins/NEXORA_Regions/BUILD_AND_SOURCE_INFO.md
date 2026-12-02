# NEXORA_Regions — source and build status

- Original distributable: `artifacts/NEXORA_Regions.jar.zip`.
- Extracted runtime resources and class files: `runtime/`.
- Recovered Java source: `src-decompiled/`.
- CFR 0.152 could not reconstruct the original bytecode for `RegionsModule.onInteract` and `RegionsModule.handle`; these two methods were reimplemented using the surrounding event handlers, menu actions, and helper methods.
- The recovered project now has a Maven build targeting Java 21 and Nukkit-MOT `1.26.60-R1`.
- The plugin descriptor and default configuration are copied from `runtime/` into the built JAR.
- Build locally with `mvn clean package` from this directory, or use `.github/workflows/nexora-regions-build.yml`.

Important: this is reconstructed code, not the original source. A successful CI compile does not replace in-game regression testing. Test on a staging server and keep a backup of `plugins/NEXORA_Regions/regions.yml` before updating a live server. No region data format or arena behavior is intentionally changed.
