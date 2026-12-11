# MiniRTC in NexView

NexView maintains this copy in its source tree. The base revision is recorded in
`UPSTREAM_REVISION`. This directory includes NexView's local transport changes
and the original license and attribution files.

The NexView integration uses its own transport profile and browser channel
identifiers. The vendored source is reviewed and updated together with the rest
of NexView.

The following archives are inputs to the local Xmake recipes. When updating
one, review the upstream changes and update the recipe's checksum together.

| Archive | Source revision |
| --- | --- |
| `thirdparty/aom/aom-v3.9.0.tar.gz` | AOM fork commit `6cab58c3925e0f4138e15a4ed510161ea83b6db1` |
| `thirdparty/libyuv/libyuv-2025.8.14.tar.gz` | libyuv fork commit `ec10b61c58ee4b8fbe648d2744d9dad9ccba6430` |
| `thirdparty/openfec/openfec-1.4.2.tar.gz` | OpenFEC fork release archive `1.4.2` |
