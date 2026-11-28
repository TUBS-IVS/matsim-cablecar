# Provenance of the grid base files

The four files in this directory are MATSim's `pt-tutorial` scenario. They were copied byte-identically on 2026-11-06 from:

- artifact `org.matsim:matsim-examples:2026.0`
- jar entries `test/scenarios/pt-tutorial/<name>` for `0.config.xml`, `multimodalnetwork.xml`, `transitschedule.xml` and `transitVehicles.xml`

`.gitattributes` keeps them `-text`, so Git does not change their line endings. `CreateCablecarGridExample` reads them as main resources. The SHA-256 of each file is pinned by `GridResourcesProvenanceTest`.
