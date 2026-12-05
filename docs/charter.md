# DynamisTexture charter (2026-12-05)

DynamisTexture is the texture counterpart of MeshForge. It turns source images into GPU-ready KTX2
textures.

**Origin:**
- It was proposed as item N2 in the Dynamis boundary audit (MeshForge
  `docs/dynamis-boundary-audit-2026-12-04.md`), and the owner approved it (decision A4).
- The audit tied its work order to the renderer rewrite, because texture code currently lives only in the
  old renderer's backends.
- On 2026-12-05 the owner chose to start the renderer-independent half now, in its own session, in
  parallel with the restructure.

**The contract with the renderer is a KTX2 file.** The renderer reads standard KTX2, so the library's
output format is fixed by a Khronos specification rather than by an API the renderer hasn't designed
yet.

## Build now: the renderer-independent half

- **Decode:** PNG, Radiance HDR, JPEG and OpenEXR, including 16-bit and floating-point data.
- **Image model:** every image states its pixel format and colour space (sRGB or linear) explicitly.
- **Mipmaps:**
  - filter in linear light, converting sRGB correctly;
  - preserve alpha coverage for cut-out textures;
  - renormalize normal maps at every level;
  - support edge modes and non-power-of-two sizes.
- **Encode:**
  - BC1–BC7, including BC4 and BC5 for one- and two-channel data and BC6H for HDR;
  - ASTC, LDR first, then HDR.
- **Container:** KTX2 reading and writing.

## Wait for the renderer rewrite

- **GPU upload, residency and streaming.** These belong to DynamisGPU and MeshForge's streaming milestone.
- **Virtual-texture tiles.**
- **The format for each material slot.** Ship defaults (BC7 for colour, BC5 for normal maps, BC4 for
  single-channel data, BC6H for HDR); the renderer makes the final choice.
- **Runtime transcoding,** such as Basis Universal. On-disk supercompression (KTX2 zlib and
  Zstandard) and rate-distortion optimization moved into scope on 2026-12-05 (roadmap O4, M10).

## Defaults to confirm with the owner

**Confirmed by the owner on 2026-12-05**, with a third decision: everything written for this library is
Java. See decisions O1–O3 in [the roadmap](dynamistexture-roadmap.md).

1. **Write the decoders rather than use the JDK's ImageIO.**
   - Why: ImageIO needs the desktop (AWT) module, handles 16-bit data and colour profiles poorly, and has
     no EXR or HDR support.
   - Order: PNG and HDR first, then JPEG, then EXR.
2. **Write the encoders in pure Java,** using the Vector API where it pays, rather than calling C++
   reference encoders through JNI. Measure them against those encoders.

## Verification references

Every piece is checked against an external reference, the way MeshForge is compared against
meshoptimizer (MeshForge `tools/benchmarks/meshopt-compare`).

| Piece | Reference |
|---|---|
| PNG decoding | PngSuite |
| EXR decoding | The OpenEXR sample images |
| KTX2 output | KTX-Software's `ktx validate` |
| BC encoding | bc7enc_rdo and Compressonator: PSNR, SSIM and speed |
| ASTC encoding | Arm's astcenc: PSNR and speed |

Record each fixture's license. A fixture whose license forbids committing it is supplied at test time and
reported as a skipped test when absent, like MeshForge's BrainStem fixture.

## First milestone, in outline

It ends when a PNG is cooked into a KTX2 file with all of these:
- a full, sRGB-correct mip chain;
- BC7 blocks;
- a passing result from `ktx validate`;
- BC7 quality and speed reported against bc7enc_rdo.

The managing session turns this charter into `docs/dynamistexture-roadmap.md` and the first work order.
