# Unreleased

## 0.2.0

- Cook version 2 generates integer Q24 mip levels using the shared CPU/GPU plan.
- AUTO selects BC7 for colour and cut-outs, BC5 UNORM for normals, and BC4 UNORM for single-channel data. Multi-channel data uses linear BC7. Explicit formats include BC1, BC2, BC3, signed BC4/BC5 and RGBA8. [Material-slot contract](../material-slots.md)
- The shared block API encodes and decodes BC1–BC5 and BC7. The encoder quality setting is `BlockQuality`. [Block formats](../bc-formats.md)
