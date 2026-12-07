# BC1–BC5 block formats

`BlockDecoder.decode(format, blocks, width, height)` returns stored component codes. The Vulkan format specifies the transfer function, signedness and alpha interpretation. Blocks cover 4×4 texels. An image level stores whole blocks in row-major order, including its partial right and bottom edges. The decoder requires the exact byte count, checks the image decode limits and crops padding when writing the image. `decodeBlock` returns all sixteen texels.

## Wire layouts

All multibyte fields are little-endian. For texel `i = 4*y + x`, its selector starts at bit `i * bitsPerSelector` within the index field, starting at bit zero. Direct3D §19.5.5 gives the memory layout. Khronos describes BC5 explicitly as “the red channel has offset 0 and length 64 bits and the green channel has offset 64 and length 64 bits.” [Direct3D 11.3 functional specification](https://microsoft.github.io/DirectX-Specs/d3d/archive/D3D11_3_FunctionalSpec.htm#BCMemoryLayout) · [Khronos Data Format 1.4, BC5](https://registry.khronos.org/DataFormat/specs/1.4/dataformat.1.4.html#bc5_channels)

| Format | Bytes | Fields in increasing byte order | Output |
|---|---:|---|---|
| BC1 | 8 | Two 16-bit RGB565 endpoints (red in bits 11–15), then 16 two-bit selectors | RGBA8 |
| BC2 | 16 | 16 four-bit alpha codes, then a BC1 colour block | RGBA8 |
| BC3 | 16 | Unsigned BC4 alpha block, then a BC1 colour block | RGBA8 |
| BC4 | 8 | Two byte endpoints, then 16 three-bit selectors in 48 bits | R8 UNORM or SNORM |
| BC5 | 16 | Independent BC4 blocks for red and green, respectively | RG8 UNORM or SNORM |

## BC1–BC3 colour and alpha

Direct3D §19.5.3 promotes UNORM values by bit replication. For 5-bit red and blue, use `(v << 3) | (v >> 2)`. For 6-bit green, use `(v << 2) | (v >> 4)`. Promoting a 5-bit value of 3 gives 24. Rounding the exact scaled quotient would give 25. [UNORM promotion](https://microsoft.github.io/DirectX-Specs/d3d/archive/D3D11_3_FunctionalSpec.htm#UNORMPromotion)

For BC1, compare the two unsigned packed endpoint words. When `c0 > c1`, Direct3D specifies “color_2 = (2 * color_0_p + color_1_p) / 3” and “color_3 = (color_0_p + 2 * color_1_p) / 3”. The Java decoder selects the nearest integer for each third. In pinned rgbcx, `cBC1IdealRound4` computes `(r0 * 2 + r1 + 1) / 3` and `(r1 * 2 + r0 + 1) / 3`, and likewise for green and blue. The added one rounds only remainders of two upwards. [Direct3D §19.5.6](https://microsoft.github.io/DirectX-Specs/d3d/archive/D3D11_3_FunctionalSpec.htm#BC1) · [rgbcx.cpp lines 2935–2985](https://github.com/richgel999/bc7enc_rdo/blob/b9438627eef73a1157e84201b6fa6eb2ffd6d9f0/rgbcx.cpp#L2935)

Otherwise entry 2 is the truncated midpoint and entry 3 is black. The Vulkan RGB variant makes that black opaque. The RGBA variant and DXGI BC1 make it transparent. Every other entry is opaque. BC2 and BC3 always use the four-colour palette, including equal or reversed endpoints. Both Direct3D sections say “Four-color block: derive the other two colors” without a comparison. BC2 expands each alpha nibble by multiplying by 17. For BC3, “Alpha values decode as with BC4U.” The sRGB variants label the stored RGB codes as sRGB and keep alpha linear. [Khronos BC1 RGB and RGBA](https://registry.khronos.org/DataFormat/specs/1.4/dataformat.1.4.html#s3tc_bc1_alpha) · [Direct3D BC2](https://microsoft.github.io/DirectX-Specs/d3d/archive/D3D11_3_FunctionalSpec.htm#BC2) · [Direct3D BC3](https://microsoft.github.io/DirectX-Specs/d3d/archive/D3D11_3_FunctionalSpec.htm#BC3)

## Scalar palettes

Entries 0 and 1 select the endpoints. Compare the original bytes as unsigned integers for UNORM and as signed integers for SNORM. For interpolation, a signed code of −128 represents −127 (both represent −1). The integer comparison precedes that normalization. If the first endpoint is greater, indices 2–7 traverse the interval in sevenths. Otherwise indices 2–5 traverse it in fifths and indices 6–7 select the extremes, 0 and 255 or −127 and 127. [Direct3D BC4U](https://microsoft.github.io/DirectX-Specs/d3d/archive/D3D11_3_FunctionalSpec.htm#BC4U) · [Direct3D BC4S](https://microsoft.github.io/DirectX-Specs/d3d/archive/D3D11_3_FunctionalSpec.htm#BC4S)

For interpolated index `k` and denominator `d`, the exact numerator is `(d + 1 - k)*e0 + (k - 1)*e1`. Java rounds the fraction to the nearest stored byte, with ties away from zero. The Direct3D filtering requirement, “Filtering must occur with at least UNORM16 precision”, applies to hardware sampling. This API returns eight-bit images. rgbcx truncates its unsigned scalar output, which can differ by one code. [Direct3D §19.5.9–12](https://microsoft.github.io/DirectX-Specs/d3d/archive/D3D11_3_FunctionalSpec.htm#BC4U) · [Reference measurements](../tools/texture-compare/README.md#decoder-conformance)

## BC6H unsigned and signed RGB

Each block stores three binary16 channels in one or two subsets. The two-subset layout uses the first 32 BPTC partition masks. Each subset's anchor omits its most significant index bit. For transformed endpoints, sign-extend each delta, add the first endpoint, wrap to its precision, then interpret the result in the format's signedness. Khronos specifies that “the values from _E_₀ are used as a base to offset all other endpoints, wrapped at the number of endpoint bits.” [Khronos BPTC float tables](https://registry.khronos.org/DataFormat/specs/1.4/dataformat.1.4.html#BPTC)

Expand endpoints before interpolation. The Direct3D palette numerator is `a * (64 - w) + b * w + 32`, shifted right six. Final scaling truncates the magnitude by 31/64 (unsigned) or 31/32 (signed). Direct3D takes the sign *after* scaling, so an interpolant of −1 yields positive zero. Khronos's signed pseudocode takes the sign before scaling and can produce negative zero. Tag 15 can encode negative infinity. Reserved tags 19, 23, 27 and 31 produce black with half-float alpha `0x3c00`. Direct3D specifies “the alpha channel should always return 1.0 regardless of the mode.” [Direct3D 11.3 §19.5.13](https://microsoft.github.io/DirectX-Specs/d3d/archive/D3D11_3_FunctionalSpec.htm#BC6HFinishUnquantize)

Compressonator 4.6.0 truncates its weighted sum toward zero during interpolation. In mode 5 (wire tag 10), its assignment to `by` ends before the expression for bit 4. The resulting blue endpoint omits block bit 40. The Java decoder retains that bit. The comparison tool replays both AMD operations and checks every RGB and alpha code against the external CLI output. [AMD decoder source](https://github.com/GPUOpen-Tools/compressonator/blob/095a143ad8cfbf9ed5afa4ea63c735bfd0fd04dd/cmp_compressonatorlib/bc6h/bc6h_decode.cpp#L448)

| Wire tag | Seeded blocks per sign | UF blocks differing | SF blocks differing |
|---:|---:|---:|---:|
| 0 | 25015 | 411 | 879 |
| 1 | 25018 | 1472 | 3968 |
| 2 | 3129 | 2796 | 2329 |
| 3 | 3118 | 47 | 82 |
| 6 | 3079 | 2763 | 2315 |
| 7 | 3176 | 2610 | 1963 |
| 10 | 3055 | 2906 | 2700 |
| 11 | 3168 | 3092 | 2983 |
| 14 | 3108 | 49 | 103 |
| 15 | 3115 | 3101 | 3112 |
| 18 | 3203 | 92 | 188 |
| 19 | 3130 | 0 | 0 |
| 22 | 3109 | 89 | 192 |
| 23 | 3081 | 0 | 0 |
| 26 | 3149 | 102 | 189 |
| 27 | 3089 | 0 | 0 |
| 30 | 3170 | 382 | 1110 |
| 31 | 3088 | 0 | 0 |

The 100,000 blocks use `java.util.Random(0x4449524543543344L)`. Both signs had zero unexplained sample differences. [Reproduction](../tools/texture-compare/README.md#bc6h-conformance)

## KTX2 descriptors

| Model | ID | Sample channel IDs at bit offsets 0 and 64 |
|---|---:|---|
| BC1A | 128 | 0 for RGB or 1 for RGBA, a single 64-bit sample |
| BC2 | 129 | 15 (alpha), 0 (colour) |
| BC3 | 130 | 15 (alpha), 0 (colour) |
| BC4 | 131 | 0 (data), a single 64-bit sample |
| BC5 | 132 | 0 (red), 1 (green) |

Each sample has a stored bit length of 63, which encodes 64 bits. The dimensions field is (3,3,0,0), and plane 0 holds the block byte count. The transfer function is linear or sRGB. A separate alpha sample in an sRGB format sets the LINEAR qualifier. SNORM sets SIGNED and uses `INT32_MIN` and `INT32_MAX` for the sample bounds. UNORM uses 0 and `UINT32_MAX`. Level offsets are aligned to the block byte count. All twelve new descriptors were byte-identical to KTX-Software 4.4.2 `ktx create --raw` output. [Khronos Data Format §5.6.1–5, tables 30–44](https://registry.khronos.org/DataFormat/specs/1.4/dataformat.1.4.html#bc1_channels)
