# Provenance: Sioux Falls inputs

These inputs are copied from the calibrated Sioux Falls scenario of the TUBS-IVS repository
`matsim-siouxfalls-ptopt`. Nothing was regenerated; the files are byte-for-byte copies except for the one
config edit listed below.

## Source

- Repository: https://github.com/TUBS-IVS/matsim-siouxfalls-ptopt
- Commit: `a580ee21af6eee68424e6f3d1a6ad8014f693751` (master at copy time, merge of PR #12 `s4-feeder-availability`)
- Commit date: 2026-10-15T13:46:06+02:00
- Source directories: `scenarios/siouxfalls-osm/` and `scenarios/siouxfalls-2014/Siouxfalls_vehicles.xml`

## Files

Column "Source SHA-256" is the hash of the file in the source commit. Column "Copy SHA-256" is the hash of the
file here. They are equal except for `config.xml`, which carries the one edit below.
The `*.provenance.txt` files are the top-level files of `scenarios/siouxfalls-osm/`; the `feeder/` provenance files
belong to the feeder inputs and are not copied.

| Copied file | Source path (in the source commit) | Size (bytes) | Source SHA-256 | Copy SHA-256 |
|---|---|---|---|---|
| `config.xml` | `scenarios/siouxfalls-osm/config.xml` | 8918 | `da4162b1781499481612f2cb4db743dad3e57c1857dcb468c37f163cbff436c8` | `1a67f6030a3223150fd056939967bbfa62f1cb6cd61983fba525a3d5288f7438` |
| `network.xml.gz` | `scenarios/siouxfalls-osm/network.xml.gz` | 548344 | `cddd13ecae2fcb9260f08da2e38445e59c2abe4ece39f22c8fe610ef1b590489` | `cddd13ecae2fcb9260f08da2e38445e59c2abe4ece39f22c8fe610ef1b590489` |
| `population.xml.gz` | `scenarios/siouxfalls-osm/population.xml.gz` | 4794937 | `a457578792eb93ea0590d9ceb30df9e253104c8d0e71e5db9efb8dcbddae13bd` | `a457578792eb93ea0590d9ceb30df9e253104c8d0e71e5db9efb8dcbddae13bd` |
| `facilities.xml.gz` | `scenarios/siouxfalls-osm/facilities.xml.gz` | 502007 | `40020af4f44123bd9b5d86b48d2f3aa15037dd3d72a54a83b1f80880e462da3a` | `40020af4f44123bd9b5d86b48d2f3aa15037dd3d72a54a83b1f80880e462da3a` |
| `transitSchedule.xml.gz` | `scenarios/siouxfalls-osm/transitSchedule.xml.gz` | 18409 | `1d53da7d1c1a7dcfe61200b8bea921b2f8064c8a745c0401da3edd91637e258e` | `1d53da7d1c1a7dcfe61200b8bea921b2f8064c8a745c0401da3edd91637e258e` |
| `vehicles.xml` | `scenarios/siouxfalls-osm/vehicles.xml` | 602 | `d8b6c8bb6d3d68f35c7c5fbfdd8b2703171d7738fa5a33c62ebc2004ea0c17d5` | `d8b6c8bb6d3d68f35c7c5fbfdd8b2703171d7738fa5a33c62ebc2004ea0c17d5` |
| `config-feeder.provenance.txt` | `scenarios/siouxfalls-osm/config-feeder.provenance.txt` | 1174 | `e6fe44ece06405b1615a42c98db719c35bc35ec1e7626c0836cd16ad0e1e4363` | `e6fe44ece06405b1615a42c98db719c35bc35ec1e7626c0836cd16ad0e1e4363` |
| `facilities.provenance.txt` | `scenarios/siouxfalls-osm/facilities.provenance.txt` | 1071 | `ddce015dad0e0930a10d645eaae0a24144b4d0783f7403b3ebd978860f481dcf` | `ddce015dad0e0930a10d645eaae0a24144b4d0783f7403b3ebd978860f481dcf` |
| `network-car.provenance.txt` | `scenarios/siouxfalls-osm/network-car.provenance.txt` | 1849 | `64029fc9f0b52366931f46334bcc173372a26793eac038fbb6aa1f2b7a77992c` | `64029fc9f0b52366931f46334bcc173372a26793eac038fbb6aa1f2b7a77992c` |
| `population.provenance.txt` | `scenarios/siouxfalls-osm/population.provenance.txt` | 532 | `ba887cebe0698cd9770578f9a8f446f68374a86ecb07e92a8c6e09e6f302b7ce` | `ba887cebe0698cd9770578f9a8f446f68374a86ecb07e92a8c6e09e6f302b7ce` |
| `transit.provenance.txt` | `scenarios/siouxfalls-osm/transit.provenance.txt` | 5845 | `374ff6b33907f7919b40eb75869272c31dba831fd1fd99dbfa2ab63b18e56274` | `374ff6b33907f7919b40eb75869272c31dba831fd1fd99dbfa2ab63b18e56274` |
| `vehicles.provenance.txt` | `scenarios/siouxfalls-osm/vehicles.provenance.txt` | 410 | `77241a5004cf79000256a8fbecaf27f79f81c98c5cc2cb57c4d0876e5973c88f` | `77241a5004cf79000256a8fbecaf27f79f81c98c5cc2cb57c4d0876e5973c88f` |
| `Siouxfalls_vehicles.xml` | `scenarios/siouxfalls-2014/Siouxfalls_vehicles.xml` | 109701 | `560bd51466eda41a616cadc3535cebf8faefb6558fdfe6cc3948670c38fd702a` | `560bd51466eda41a616cadc3535cebf8faefb6558fdfe6cc3948670c38fd702a` |

## The one config edit

In `config.xml`, module `transit`, parameter `vehiclesFile`:

- source: `../siouxfalls-2014/Siouxfalls_vehicles.xml`
- copy: `Siouxfalls_vehicles.xml`

No other line differs from the source file. The copy has no CRLF line endings, as in the source.

## Calibrated constants

Scoring constants (`scoring` > `parameterset scoringParameters` > `modeParams`, `constant`), in utils:

| Mode | Constant |
|---|---|
| car | -0.19211930109292855 |
| pt | -0.04074454530231969 |
| walk | 0 |

Source: `docs/S3-RESULTS.md` in the source commit, study `sf26-d13-case1`, run 007 (full precision from
`calibration/sf26-d13-case1/params/run7.yaml`, which is local and gitignored in the source repository). The
recalibration met the stop rule in run 007.

Other settings carried over unchanged: `qsim` flow and storage capacity factors 1.00 (100 % population), 1 QSim
thread, `controller.mobsim` = `qsim`, time step 1 s.

## Verified counts

`transitSchedule.xml.gz` has 10 transit routes and 2 040 departures. The 2 040 departures reference 2 040 distinct
vehicle ids, and `Siouxfalls_vehicles.xml` defines exactly these 2 040 vehicles. These counts are checked by
`src/test/java/org/matsim/contrib/cablecar/examples/SiouxFallsInputsTest.java`.

## v2 edits

`config.xml` differs from the copied calibrated state in these places (cablecar v2 design, section 9). The mode constants
are start values for a recalibration (section 9.4), not calibrated ones.

| Setting | Copied state | v2 |
|---|---|---|
| car `monetaryDistanceRate` | -0.0004 | -0.00015 |
| car `constant` | -0.19211930109292855 | -0.246 (start value) |
| pt `constant` | -0.04074454530231969 | 0.052 (start value) |
| module `cablecar` | none (the runner set `cablecarFile`) | `cablecarFile` `cablecar.xml`, parameter set `fare` with `fare` 1.5 |
| controller `writeEventsInterval`, `writePlansInterval` | 1000 | 50: the values `RunCablecarSiouxFalls` used to force over the file; the config file now wins over the runner |

The table above keeps the calibrated constants of the section "Scoring constants" for the record. `RunCablecarSiouxFalls` sets the
constants of a calibration run from a yaml file (`--yaml`) and does not touch the file.
