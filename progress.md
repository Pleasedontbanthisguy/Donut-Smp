<!-- coderabbit-ai-generated:v1 -->

# Client ingestion compatibility progress

Status: **incomplete**. These checks cover received Minecraft data, not every possible server transformation. No packet capture was needed for the local fixtures.

## Observed cases and coverage

- **Contradictory block information:** the existing storage and spawner readers can retain a separately received block-entity claim when the corresponding block state is masked. It remains an unverified server claim. The fresh local mixed-chunk fixture checked chest and spawner reports and their cleanup. Earlier local Paper 26.4.1 tests also exercised Anti-Xray modes 1 and 2 with chest and spawner masking; those results were not rerun in this change.
- **Player identity information omitted:** the existing ESP packet reader retains a received player spawn when the usual player-info entry is missing. Fresh integrated and Paper fixtures verified the report and removal path. In the new Paper fixture, the server made the actor hidden below Y=-54 and then **deliberately injected** the spawn packet; the result does not show a natural information leak.
- **Out-of-order supplied observation times:** storage reports are ordered by their supplied timestamps, and an older observation cannot replace or clear an existing newer report at the same position. Synthetic tests cover expiry, capacity, and timestamp overflow. These are local observation timestamps; they do not recover network or server send order. A late old observation after a report was removed can still be accepted because there is no tombstone.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:35a1d448f96ae005987d4e392bd8a6f260611e4a53e53a184b02769add9df3c0 -->

- **Independent player observations:** Player Finder and the ESP report reader now accept an older supplied timestamp for a different entity while rejecting older events for the same entity. The readers keep reports in timestamp order, bound their per-entity clocks, and preserve active reports against clock eviction. Synthetic tests cover lifecycle, expiry and capacity. On normal client paths these timestamps are local receipt times, so this does not reconstruct network send order. The ESP removal API has no removal timestamp; old data can still reappear after removal or after a bounded clock is evicted.
- **Absolute position variants:** existing Player Finder code accepts linear and stepped Minecraft position paths and uses the final point; synthetic tests cover both. Relative coordinates without a dependable base are detected and rejected, not reconstructed. The [Minecraft protocol reference](https://minecraft.wiki/w/Java_Edition_protocol/Packets#Teleport_Entity) describes the absolute position paths.

<!-- /coderabbit-ai-generated:v1 -->
- **Malformed or unsupported player packet shapes:** Player Finder and the ESP packet reader now emit structural diagnostics for the cases reaching those helpers, including invalid positions, missing anchors, relative axes, and old timestamps. Tests cover deduplication, privacy, session reset, and the cap. Logs exclude IDs, coordinates and UUIDs; after 16 unique shapes, further shapes are suppressed with a notice.

## Not covered

- **Arbitrary field renaming or type coercion:** typed Minecraft packets arrive after their schema has been decoded. Structure alone cannot uniquely identify renamed fields or their units without a contract or representative inputs.
- **Unknown encoding, padding, compression, or network chunk splitting:** no such alternate format was identified in these helpers. Framing and decompression are upstream in the network transport, which this task excludes. The tested chunk-section work slicing is local processing, not wire-fragment reassembly.
- **Decoys and indistinguishable false reports:** a valid-looking server claim cannot be proven genuine from its shape alone. Mismatches are retained as unverified, not silently promoted to confirmed storage.
- **Arbitrary ID or registry remapping:** the current reader relies on Minecraft's decoded types and registry. It cannot infer an unknown remapping without a mapping or other distinguishing information.
- **Withheld data:** no method here locates an object or player when the server supplies no revealing observation. The prior local hide-player test saw no position report before its deliberate injection; that observation applies only to that test.
- **General wire reordering or full accuracy:** no shared server sequence is available in these readers, and there is no defined full-range accuracy dataset. The timestamp fix and local fixtures do not establish universal compatibility or a 0.1% accuracy target.

## Fresh verification

- `./gradlew runStoragePacketReportsTest runUntrackedEntityPositionsTest runESPPlayerPacketReportsTest runChunkSectionScanTest runStorageBlockStatesTest runPlayerFinderIndexTest runSpawnerSignalsTest runDropPacketReportsTest --no-daemon --max-workers=2 --no-parallel`: exit 0; `BUILD SUCCESSFUL in 40s`.
- Local integrated player-packet fixture: `PLAYER_PACKET_PASS`, exit 0.
- Local integrated masked-storage fixture: `STORAGE_CHUNK_MASK_PASS`, `CHUNK_ENTITY_REPORT_PASS`, `CHUNK_SPAWNER_UPDATE_PASS`, and `CHUNK_ENTITY_CLEANUP_PASS`, exit 0.
- Two-client local Paper depth-hiding fixture: `DEPTH_FIXTURE_ABOVE_VISIBLE=true`, `DEPTH_FIXTURE_BELOW_HIDDEN=true`, `DEPTH_FIXTURE_SYNTHETIC_SPAWN_SENT`, and `PAPER_PLAYER_ESP_PASS`; both clients exited 0. The server was stopped cleanly. The test fixture modifies blocks in its disposable world.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:8b974e1b261c60662b27a515ed6685ec5b36ac3c925ff734950a30d20f83e69b -->

## Follow-up verification

- `./gradlew runUntrackedEntityPositionsTest runESPPlayerPacketReportsTest runPlayerFinderIndexTest runPlayerFinderHistoryTest --no-daemon --max-workers=2 --no-parallel`: exit 0; `BUILD SUCCESSFUL in 15s`. Both independent-entity cases failed before the change and passed afterward.
- Local integrated player fixture: `PLAYER_PACKET_PASS`, exit 0. The local Paper depth-hiding fixture again returned `DEPTH_FIXTURE_ABOVE_VISIBLE=true`, `DEPTH_FIXTURE_BELOW_HIDDEN=true`, `DEPTH_FIXTURE_SYNTHETIC_SPAWN_SENT`, and `PAPER_PLAYER_ESP_PASS`; both clients and the server exited 0. The spawn was deliberately injected by the fixture.
- `./gradlew assemble --no-daemon --max-workers=2 --no-parallel`: exit 0; client JAR passed archive integrity and affected-class checks.

These tests do not measure FPS, quantify a twofold improvement, or prove behavior with other server plugins. The timestamp tests are synthetic; normal callers use local receipt timestamps. The full regression build was not rerun.

<!-- /coderabbit-ai-generated:v1 -->
