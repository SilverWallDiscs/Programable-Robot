# RobOS Flow decisions

## Phase 1

1. The shared model lives in src/main/.../flow/model and has no Fabric, Minecraft, client or GraalPy dependencies.
2. Port IDs are stable identifiers local to each node. Display names are separate.
3. Ports are either FLOW ports or typed data ports. Flow edges connect FLOW outputs to FLOW inputs only.
4. Exact types connect directly; ANY is a wildcard; NUMBER, BOOL, DIRECTION, ITEM_ID and BLOCK_ID may feed STRING inputs. No implicit POS, LIST or DICT conversion is performed.
5. The serializer checks node/port existence, output-to-input direction and compatible port types. Required inputs, cycles, orphan nodes and upgrade requirements belong to the Phase 3 validator.
6. ROBOS_FLOW|2 is deterministic line-oriented text. Arbitrary strings and frame membership IDs use URL-safe Base64 so separators and line breaks cannot corrupt records.
7. Frames persist member node IDs; removing a node also removes it from frames. Serializing or loading a frame that references a missing node is rejected. Older v2 FRAME records without membership remain readable.
8. Small files remain readable text. Above 24 KiB, storage uses a ROBOS_FLOW|2 header and GZIP| URL-safe Base64 data when it is smaller. Decompression has a strict output cap.
9. Initial model defaults are 300 nodes, 1 MiB stored and 2 MiB decompressed. Server-configurable enforcement belongs to Phase 6.
10. Each v1 node becomes a v2 node with a value parameter. nextId becomes a FLOW edge from next to in. Missing START nodes are inserted as the previous parser did.
11. RobOSFlowGraph stays temporarily in the client package as a compatibility facade; the screen will be extracted in Phase 5.
12. GraalPy remains the only execution engine.
13. run_flow still accepts generated Python at this stage. Phase 6 must replace it with a graph payload validated and compiled by the server.

## Deferred
- Parallel execution is omitted until safe GraalPy semantics are demonstrated.
- .py files are not reverse-converted into graphs automatically.
- Missing upgrades should be warnings, not compiler errors, because existing API calls often return False.
