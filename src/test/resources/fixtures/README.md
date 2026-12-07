# Texture conformance fixtures

**Radiance HDR.** The KTX2 conformance suite filters the crop through eight HDR levels, packs each of the four uncompressed float formats, and validates and reads back every level. `hdr/kloofendal.hdr` is the 128×128 crop at (800, 240) of the 2K Kloofendal 48d Partly Cloudy panorama. The test-only Java `RgbeWriter` writes normalized RGBE codes in literal new-RLE packets. `RadianceTest` also builds orientation and packet edge cases from explicit COLR words. [CC0 source](https://polyhaven.com/a/kloofendal_48d_partly_cloudy) · [Source digest](../../../../tools/corpus/corpus.tsv)

**PngSuite** is Willem van Schaik’s 2017-07-19 distribution, including its logo, original README and permission notice. The archive SHA-256 is `f9b919cbc2dbca6284941c50adbe23294e3d6fb1d005a06ef5686835c7d2de60`. [Upstream archive](http://www.schaik.com/pngsuite/PngSuite-2017jul19.zip)

**ICC** uses the CC0 sRGB-v4 profile from Compact ICC Profiles. The distribution includes its CC0 dedication in `icc/LICENSE`. [Upstream profile](https://github.com/saucecontrol/Compact-ICC-Profiles/blob/ca0a34b4047e3ebdefc0196759a4d88b85b104b4/profiles/sRGB-v4.icc)

**Regression hashes** cover canonical straight RGBA16 in row-major order, with big-endian components. Regenerate from the independent reference after test compilation with `java -cp target/classes:target/test-classes org.dynamisengine.texture.decode.PngReference`. The TSV contains one filename and SHA-256 per line. For `tbbn0g04.png`, the reference derives alpha from the original 4-bit sample and the PNG transparency key. Hand-built PNGs and ICC profiles are generated in Java in the test suite.

The mip comparison uses the original albedo, normal, roughness and leaf crops. The complete cooked-file digests are in the [cook version history](../../../../docs/cook-versions.md).

**Leaf cut-out** is a 128×128 crop at (0, 768) of Rico Cilliers’ CC0 *Potted Plant 02*. RGB comes from the 1K leaf diffuse PNG; alpha is the 1K leaf opacity sample scaled to 8 bits. Source SHA-256 values are `c664ad56c2117d82ea3b6907d0e6554f1d627da05e0f3e28f71e31bea98c667f` (diffuse) and `af56887c4a14b1ace924906529ee56d46ad102e0738bcdf53569a57ce1a56bd1` (opacity). [Asset and artist](https://polyhaven.com/a/potted_plant_02) · [License](https://polyhaven.com/license)

**BC7 reference.** The 64×64 albedo and OpenGL tangent-space normal crops start at (256, 320) in Potted Plant 02’s 1K pot maps. Scale each stored 16-bit sample to eight bits with nearest rounding. The source PNGs have SHA-256 `8988e4ce4d985162e5753b9864eb0971c72532d6f1e9914a513b04570a5b3449` and `ca1e14ed985c58c4a3f64b48d1f9efd51e407e8e99eafa6d92ccab3e8de664b1`, respectively. [Albedo source](https://dl.polyhaven.org/file/ph-assets/Models/png/1k/potted_plant_02/potted_plant_02_pot_diff_1k.png) · [Normal source](https://dl.polyhaven.org/file/ph-assets/Models/png/1k/potted_plant_02/potted_plant_02_pot_nor_gl_1k.png)

Generate the inputs with `java tools/texture-compare/FixtureInputs.java DIR DIFFUSE.png NORMAL.png` and copy `mip/plant-leaves.png` to `DIR/cutout.png`. The generator fills 15,000 blocks with the 17³ RGB cube at three alpha codes, 256 opaque grays and five final white padding blocks. In that directory, run the pinned Linux executable as `bc7enc -U -u6 NAME.png NAME.dds NAME-decoded.png` for albedo, cutout, normal and solids. The executable writes decoded RGB and a separate grayscale RGB image containing decoded alpha. The tests read both. [Reference build and versions](../../../../tools/texture-compare/README.md)

**Colour encoder regressions.** `colour-regression.tsv` pins BC1, BC2 and BC3 at every quality for each CC0 crop. BC1 thresholds the cut-out at 128. The floors score BC1 on RGB and BC2/BC3 on RGBA.

**Scalar encoder regressions.** `scalar-regression.tsv` pins the encoded byte SHA-256 and minimum decoded PSNR for the three CC0 crops at every BC4/BC5 sign and quality. BC5 uses R/G, BC4 uses green for albedo and normals and alpha for cut-outs. SNORM uses the M2 symmetric mapping.

**BC1–BC5 reference.** The two pinned CLIs encode the same CC0 albedo, normal and leaf crops as BC7, plus a generated 64×64 grid of 256 constant-colour blocks. `bc/rgbcx/` contains DX10 DDS blocks and the original unpacked RGB and alpha PNGs. `bc/amd/` contains DX9 FourCC DDS blocks and the reference's uncompressed DDS images, including signed RGBA bytes. Their channel masks determine component order. `BC1-alpha` enables AMD's punch-through threshold, and `BC1-opaque` disables rgbcx's black/transparent shortcut. [Generation commands and per-format counts](../../../../tools/texture-compare/README.md)

**Roughness golden.** Crop the CC0 *Rusty Painted Metal* 2K roughness map at (256, 320) to 64×64. The source SHA-256 is `fc4808d762d106cb4155d51b5580a7cb889880b62659ec5736ab830dfc39efcd`. Run `java tools/texture-compare/FixtureInputs.java --roughness original.png src/test/resources/fixtures/cook/roughness.png` to reproduce its stored eight-bit gray samples. The 13×7 cook gradient is generated by `CookGoldenTest`. [Source](https://dl.polyhaven.org/file/ph-assets/Textures/png/2k/rusty_painted_metal/rusty_painted_metal_rough_2k.png) · [Poly Haven license](https://polyhaven.com/license)

The seven version-2 BALANCED cases use the five original inputs under AUTO, the same CC0 leaf as a BC1 cut-out, and the generated gradient as smooth-alpha BC3. BC5 and BC4 score exact scalar palettes; the normal also checks mean, p99 and maximum reconstructed angular error at each mip. The BC1 colour score includes only opaque source texels. [Material slots](../../../../docs/material-slots.md)

The release module-path consumer smoke test cooks `mip/plant-leaves.png` as BC7 sRGB and `bc7/normal.png` as BC5 UNORM. It decodes both base levels and validates each KTX2 with KTX-Software 4.4.2.

The five version-1 cook goldens use BALANCED. The cooker chooses the BC7 alpha policy from the decoded source format. `CookGoldenTest` records the file digests and per-level PSNR floors. It scores RGB for sources without alpha and RGBA for sources with alpha. `Bc7EncoderTest` separately records the FAST, BALANCED and BEST regression crops. [Encoder policy and regression method](../../../../docs/bc7-encoder.md)

**KTX2 reference** was created from the CC0 leaf crop with the release binary from KTX-Software 4.4.2. Reproduce it from the root of this repository.

```text
ktx create --format R8G8B8A8_SRGB --assign-tf srgb --generate-mipmap src/test/resources/fixtures/mip/plant-leaves.png src/test/resources/fixtures/ktx2/plant-leaves.ktx2
```

| Path | Source and license | SHA-256 |
|---|---|---|
| `cook/roughness.png` | Rusty Painted Metal, CC0 | `88e01481ddba77837039299e99c8a8315572bc7e29276cebd4842dc2cda0dc46` |
| `colour-regression.tsv` | Generated measurements of CC0 crops, Apache-2.0 | `84e07d7068ba8dd55134901c4598dfc85cce7cab098711b3ca977f151acb6855` |
| `scalar-regression.tsv` | Generated measurements of CC0 crops, Apache-2.0 | `5d5b26e5c8781979797dbe67c68fafd67191e42e80e6f4da693a05cac6d7dccc` |
| `bc/bc6h-reference.tsv` | Seeded blocks, generated here and decoded with Compressonator 4.6.0 | `4b3d3176f20996cb2fd40e4ab1b53c50258f74ebba950034227f063c354a4fa1` |
| `bc/amd/albedo-BC1-alpha-decoded.dds` | Potted Plant 02, CC0 | `aa38b690326684a93ba302ae7fdacf7f6b61144b54dbcdac94e4797d62e891cb` |
| `bc/amd/albedo-BC1-alpha.dds` | Potted Plant 02, CC0 | `c0eca643362ecc7efcacc3f4b604f7c5ac171cab9d59399a7eff7b4cf5ddf92a` |
| `bc/amd/albedo-BC1-decoded.dds` | Potted Plant 02, CC0 | `7fa6553ddd919373e8b476061b29fa3c71c8b3f420aeef533311c8abf8cff36c` |
| `bc/amd/albedo-BC1.dds` | Potted Plant 02, CC0 | `272c02400e967c3f3cfc5f6da8b87af6183110c8eda522b897a84b3572b05e76` |
| `bc/amd/albedo-BC2-decoded.dds` | Potted Plant 02, CC0 | `7fa6553ddd919373e8b476061b29fa3c71c8b3f420aeef533311c8abf8cff36c` |
| `bc/amd/albedo-BC2.dds` | Potted Plant 02, CC0 | `8b0435e82fa0e8077a27ce5cae0700b426cf6625d38f39ef3a435ba80726def8` |
| `bc/amd/albedo-BC3-decoded.dds` | Potted Plant 02, CC0 | `7fa6553ddd919373e8b476061b29fa3c71c8b3f420aeef533311c8abf8cff36c` |
| `bc/amd/albedo-BC3.dds` | Potted Plant 02, CC0 | `7508d05541bff0eb4474826e69e7fe747846a92af220bb1ac6b0273907c09962` |
| `bc/amd/albedo-BC4-decoded.dds` | Potted Plant 02, CC0 | `d146d66bd18d4594ce234d7212e7bef64b1f8d751b399e2f80166f520a0baabb` |
| `bc/amd/albedo-BC4.dds` | Potted Plant 02, CC0 | `a250ef6ef0cbf92a7475b2519c373908a1c7c6b305494f41ca5aa8b206710937` |
| `bc/amd/albedo-BC4_S-decoded.dds` | Potted Plant 02, CC0 | `c6b2f63ee1304ba302ff45808dbfe1b641f56bce0db2173c656447f5c5441f3a` |
| `bc/amd/albedo-BC4_S.dds` | Potted Plant 02, CC0 | `91532d04a762c9ab35a8f65fa54438c99142d259e11b5f58262ebc35ca86a49d` |
| `bc/amd/albedo-BC5-decoded.dds` | Potted Plant 02, CC0 | `3c52a201c181b4cf57380c29942ded93e8361ee4ff5db0ecd6218212ba6f59d9` |
| `bc/amd/albedo-BC5.dds` | Potted Plant 02, CC0 | `7c794cf06301cd2e3e0a0587607d9729b065b495ebf3834d626f592f35400e59` |
| `bc/amd/albedo-BC5_S-decoded.dds` | Potted Plant 02, CC0 | `d4c344f17dba9d760bf01b9a04d09c167350500415baf303f340fab0ed5faefa` |
| `bc/amd/albedo-BC5_S.dds` | Potted Plant 02, CC0 | `d071cdd03dd2821b99cc8488d68375697d06dd33bf30748480ccdc79149190f0` |
| `bc/amd/cutout-BC1-alpha-decoded.dds` | Potted Plant 02, CC0 | `82ec6c6fcdb33e82e7d30baa34e85f9e6547a1f198ed927f6caada51a368f0f2` |
| `bc/amd/cutout-BC1-alpha.dds` | Potted Plant 02, CC0 | `d86e4ebc893b66d509d86ed30fe5be5b0b42b31fd2fd9e738d56be6fd28e8602` |
| `bc/amd/cutout-BC1-decoded.dds` | Potted Plant 02, CC0 | `7f418a4505c1242810f2592d1b4244efbb9d6e373011d87a81ebf1284178ffc6` |
| `bc/amd/cutout-BC1.dds` | Potted Plant 02, CC0 | `1a11c4925443e1261225a2b32596e61057faeedc291f8856df223de6e1cd11c9` |
| `bc/amd/cutout-BC2-decoded.dds` | Potted Plant 02, CC0 | `4016a3e5461e2b97db2c252bdf179026f5e3afa71668c71a6dc49cd64dbc9931` |
| `bc/amd/cutout-BC2.dds` | Potted Plant 02, CC0 | `a2bcb61f3f4054273a32d4205dbb63ce2f764152df88368570b90d09372dd6af` |
| `bc/amd/cutout-BC3-decoded.dds` | Potted Plant 02, CC0 | `7ca8af1db7ee1358f3e7145f90ad9312c970407d69caaddca4e2e13f92ba50f8` |
| `bc/amd/cutout-BC3.dds` | Potted Plant 02, CC0 | `92d7113232a1c41c3022fbbc7c50d88fbb8b0809ce8346a0f6f5ab296daa68a1` |
| `bc/amd/cutout-BC4-decoded.dds` | Potted Plant 02, CC0 | `cd238ad9f5faf3f3f9bd01a662db9c3c76a9f9eaec1a64eea4ad8bcdbf712c78` |
| `bc/amd/cutout-BC4.dds` | Potted Plant 02, CC0 | `4ee1e8867c578c1b1f826a78101e64b08f565d0fc79fbd61386d8c5ed8dc5b73` |
| `bc/amd/cutout-BC4_S-decoded.dds` | Potted Plant 02, CC0 | `995b8fe107488b4d2b7c762294d00d5a4bcdb8d026a9fac5809163ef0c19baf3` |
| `bc/amd/cutout-BC4_S.dds` | Potted Plant 02, CC0 | `62a54357f4939912ff2630b0107950d1ccf8da44043daf30d9132d157fe68ba3` |
| `bc/amd/cutout-BC5-decoded.dds` | Potted Plant 02, CC0 | `2e0eeabfc3b28b6e1167b04a9aa5d5d865398c5dcf0cb59c72b1f80f11f29d1f` |
| `bc/amd/cutout-BC5.dds` | Potted Plant 02, CC0 | `ace5101ef867c9e0e05f525e61dc68c04a99b9bc65ae0edc18b6ed66794f73b7` |
| `bc/amd/cutout-BC5_S-decoded.dds` | Potted Plant 02, CC0 | `ca52c4c65e4c4a2cb3ce343a8b00958e11ed6f77804bea1f8c272621323e7cde` |
| `bc/amd/cutout-BC5_S.dds` | Potted Plant 02, CC0 | `d71d20ba7f1e998fd81dc0d414a912530427a03afc78b4361236dcbf09836b65` |
| `bc/amd/normal-BC1-alpha-decoded.dds` | Potted Plant 02, CC0 | `aa38b690326684a93ba302ae7fdacf7f6b61144b54dbcdac94e4797d62e891cb` |
| `bc/amd/normal-BC1-alpha.dds` | Potted Plant 02, CC0 | `c0eca643362ecc7efcacc3f4b604f7c5ac171cab9d59399a7eff7b4cf5ddf92a` |
| `bc/amd/normal-BC1-decoded.dds` | Potted Plant 02, CC0 | `dd5a345258791732efb5de7819b43ec96d7fc9ec85f6a66c63087de009f65075` |
| `bc/amd/normal-BC1.dds` | Potted Plant 02, CC0 | `0522d49cf3f14ba7adbf3c9a2701361ab3c6b1c24c054ea4e83c25f8d232e81b` |
| `bc/amd/normal-BC2-decoded.dds` | Potted Plant 02, CC0 | `dd5a345258791732efb5de7819b43ec96d7fc9ec85f6a66c63087de009f65075` |
| `bc/amd/normal-BC2.dds` | Potted Plant 02, CC0 | `32f83c51ab3c4d4202055be6cd648ceb779821c54681bd7fcd66bd8e15f4e4e3` |
| `bc/amd/normal-BC3-decoded.dds` | Potted Plant 02, CC0 | `dd5a345258791732efb5de7819b43ec96d7fc9ec85f6a66c63087de009f65075` |
| `bc/amd/normal-BC3.dds` | Potted Plant 02, CC0 | `32fb6443897eb9a9ce3b95af2e4da9bd9f3b1a475980b9e8e37d098910dd9379` |
| `bc/amd/normal-BC4-decoded.dds` | Potted Plant 02, CC0 | `7f3cd6e1308b05ffe05d7702a039d13cbd902cf4b88ca78c44b6a0dd857cb42f` |
| `bc/amd/normal-BC4.dds` | Potted Plant 02, CC0 | `0c30fcea771975939ee715c4cc710d66295ccefd86260a1c3a2ed5be84bc4fff` |
| `bc/amd/normal-BC4_S-decoded.dds` | Potted Plant 02, CC0 | `b40879898df3aa81a34a671aecac362654d659fdd74d70d3fad39dabca0fdeb3` |
| `bc/amd/normal-BC4_S.dds` | Potted Plant 02, CC0 | `6150cd9fc8a006c508d0736856a7851a77dba25ec620c2191bf5b40503cdfab0` |
| `bc/amd/normal-BC5-decoded.dds` | Potted Plant 02, CC0 | `63ee13ded281254a3ec4f8bce49eaac4353354f1baee37116541c13eb9e85ba3` |
| `bc/amd/normal-BC5.dds` | Potted Plant 02, CC0 | `3eafeac3d78b28f8f9cf9f38a76e0b153c269c6650bd914b89ea95e893d60103` |
| `bc/amd/normal-BC5_S-decoded.dds` | Potted Plant 02, CC0 | `d23983d36eac23cfb4394fd2b1a9a57216933e731ee481016571ad532a27bae9` |
| `bc/amd/normal-BC5_S.dds` | Potted Plant 02, CC0 | `88dd6da59ed16e59cd6043228603deaf433873493f701110535f9e82dbb69abd` |
| `bc/amd/solids-BC1-alpha-decoded.dds` | Generated solid grid | `aa38b690326684a93ba302ae7fdacf7f6b61144b54dbcdac94e4797d62e891cb` |
| `bc/amd/solids-BC1-alpha.dds` | Generated solid grid | `c0eca643362ecc7efcacc3f4b604f7c5ac171cab9d59399a7eff7b4cf5ddf92a` |
| `bc/amd/solids-BC1-decoded.dds` | Generated solid grid | `f8948ef44950a0c984cb147ff3d0a452a05c7a5343571930a1a986fc1abf53d1` |
| `bc/amd/solids-BC1.dds` | Generated solid grid | `a12836fa2728ba4bd79921dae1977a7eeb5ca56a5308136d3c47bc7af74d5cff` |
| `bc/amd/solids-BC2-decoded.dds` | Generated solid grid | `71e1ec39cf675220e533af2369c61506f860c7ccc97f14f8ef0b712c9d0a46d0` |
| `bc/amd/solids-BC2.dds` | Generated solid grid | `cc514ef7bf5082a54f9cc1bb4c86f5c8e5122eca7644f1d2ad5b37bcb372bc72` |
| `bc/amd/solids-BC3-decoded.dds` | Generated solid grid | `dc03ab8a236132615ca805a096d794126fc99d18aa76a0205543751cf906d1e7` |
| `bc/amd/solids-BC3.dds` | Generated solid grid | `f98a792d311128f4f94d12873fa84a1f34d57e66e19c9315c97781caab3e5270` |
| `bc/amd/solids-BC4-decoded.dds` | Generated solid grid | `bed8ee5dfb0487b8443fac075a0c672ada590a9d2c11a506c235ff957d44b3b2` |
| `bc/amd/solids-BC4.dds` | Generated solid grid | `d2a426cc3236ac167770cfe9b4c4931b007df56633910c5e6a004ccfbae38bfe` |
| `bc/amd/solids-BC4_S-decoded.dds` | Generated solid grid | `f8f1524b77109bc450e6ddd8ab2e881deede481d56bd3795030be586a14794df` |
| `bc/amd/solids-BC4_S.dds` | Generated solid grid | `b90e015f5c7a023bb4be8baaf090e8438c214c7bd0160fadd54c18cf2e663505` |
| `bc/amd/solids-BC5-decoded.dds` | Generated solid grid | `7ddc8c0a8b01a5b0267b79266767c4b152a3188e78ebcc574fdef4f3e8a3b091` |
| `bc/amd/solids-BC5.dds` | Generated solid grid | `e14694bde49344109b49114c15dc24785367e463c9cd4c20a7cb098cb2dda57f` |
| `bc/amd/solids-BC5_S-decoded.dds` | Generated solid grid | `b94120057f957692cbaea6610f2137e3233bffb84c95b46449870c864d752dd9` |
| `bc/amd/solids-BC5_S.dds` | Generated solid grid | `83b69e81043fdc05ddde0dcacec2c1a77a5948bd805a2405060c0ef4baaf5b8b` |
| `bc/rgbcx/albedo-BC1-opaque.dds` | Potted Plant 02, CC0 | `8f765b919fb989b0e32d90217ed1468cbb8c8389ebfa1804616d67b1d581c7ea` |
| `bc/rgbcx/albedo-BC1-opaque.png` | Potted Plant 02, CC0 | `b5c7dd2a2870d6ec696a78f52bfb7b81c545daff2310848fb38001d1b0d2023d` |
| `bc/rgbcx/albedo-BC1-opaque_alpha.png` | Potted Plant 02, CC0 | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/albedo-BC1.dds` | Potted Plant 02, CC0 | `8f765b919fb989b0e32d90217ed1468cbb8c8389ebfa1804616d67b1d581c7ea` |
| `bc/rgbcx/albedo-BC1.png` | Potted Plant 02, CC0 | `b5c7dd2a2870d6ec696a78f52bfb7b81c545daff2310848fb38001d1b0d2023d` |
| `bc/rgbcx/albedo-BC1_alpha.png` | Potted Plant 02, CC0 | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/albedo-BC3.dds` | Potted Plant 02, CC0 | `7f8c88a6771fb8bd1d864add6abded4a786336d235f77c86a5f445bf0dec6f8f` |
| `bc/rgbcx/albedo-BC3.png` | Potted Plant 02, CC0 | `e9985fa24d84c79340aa8648476f21a9669a66f0deccb6a08d6348b9499d5864` |
| `bc/rgbcx/albedo-BC3_alpha.png` | Potted Plant 02, CC0 | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/albedo-BC4.dds` | Potted Plant 02, CC0 | `28b1cce580daf8066726612eda2376d3a2d7b3e3e22ac8da5bd6c78dba85eda5` |
| `bc/rgbcx/albedo-BC4.png` | Potted Plant 02, CC0 | `e16e4cae03181de8353e1f063483b4ff78d48b212992f2ed24f11b0c4aff77ae` |
| `bc/rgbcx/albedo-BC4_alpha.png` | Potted Plant 02, CC0 | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/albedo-BC5.dds` | Potted Plant 02, CC0 | `100c7c945ca3ecd8b40db31acf178022b9738a5e5b718410b66f05697a0daef4` |
| `bc/rgbcx/albedo-BC5.png` | Potted Plant 02, CC0 | `f4802ebb3e646e6317c58ce475e4bc3b323b36173d7751276a9042cf591f1572` |
| `bc/rgbcx/albedo-BC5_alpha.png` | Potted Plant 02, CC0 | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/cutout-BC1-opaque.dds` | Potted Plant 02, CC0 | `eeaf92884596e0b944a0606d2bc409c43515fa389235c20760f07bd7312fff3d` |
| `bc/rgbcx/cutout-BC1-opaque.png` | Potted Plant 02, CC0 | `143f7cb37892d17f22236a64f9390807aa8ee7f372fdabeb3c223ae7978ad36f` |
| `bc/rgbcx/cutout-BC1-opaque_alpha.png` | Potted Plant 02, CC0 | `75ad6b014e6e61647048701021f447836fec6527701d40450ca180ace240470e` |
| `bc/rgbcx/cutout-BC1.dds` | Potted Plant 02, CC0 | `8a6f544bc65ab364f98e7419ee5b5ca3cd44beab7bbb5eb2b8b56057b73f1b1d` |
| `bc/rgbcx/cutout-BC1.png` | Potted Plant 02, CC0 | `82730463ab341c7f06dc467fce9f8cbc590f01a0d569b1463dcc1d5c10ed5d79` |
| `bc/rgbcx/cutout-BC1_alpha.png` | Potted Plant 02, CC0 | `6d7696dac675a97e0ffc58e934425e0853fd7dc543bb3ef9a429881dcafc439b` |
| `hdr/kloofendal.hdr` | Kloofendal 48d Partly Cloudy, CC0 | `96974981ac756e8ec2c04c9a0b764e1009f76400019ade77cceaf27656adabab` |
| `bc/rgbcx/cutout-BC3.dds` | Potted Plant 02, CC0 | `6658b1f3ae2b857be442a092b0df2ae28da6318288dde2125db67b2fbc87f138` |
| `bc/rgbcx/cutout-BC3.png` | Potted Plant 02, CC0 | `823afec4e75095a8d3a083d21bdde1c37823ba69a78a57edcfa6e51c8f7bc16e` |
| `bc/rgbcx/cutout-BC3_alpha.png` | Potted Plant 02, CC0 | `1eca862f5eba40cd6a5004ab6e298c45a01299a55b88ccfe3ebfa749c59bf642` |
| `bc/rgbcx/cutout-BC4.dds` | Potted Plant 02, CC0 | `08d10760aa3fd2cdb852220a2bb25186a55f89afa1e8d0d05d1278f8bf20841e` |
| `bc/rgbcx/cutout-BC4.png` | Potted Plant 02, CC0 | `e3312d89ed23fb74744f7a4aca93d99087c729d9c37e9ece43702fb779d466bc` |
| `bc/rgbcx/cutout-BC4_alpha.png` | Potted Plant 02, CC0 | `75ad6b014e6e61647048701021f447836fec6527701d40450ca180ace240470e` |
| `bc/rgbcx/cutout-BC5.dds` | Potted Plant 02, CC0 | `f15bf7a3b9d64bc7986fd07173ece7fde2f2443db99837ef645360ad2785fdb4` |
| `bc/rgbcx/cutout-BC5.png` | Potted Plant 02, CC0 | `077e7711394e4b08446c4aa55b283e9e882003cc673f1d42ca54a0352fa65c12` |
| `bc/rgbcx/cutout-BC5_alpha.png` | Potted Plant 02, CC0 | `75ad6b014e6e61647048701021f447836fec6527701d40450ca180ace240470e` |
| `bc/rgbcx/normal-BC1-opaque.dds` | Potted Plant 02, CC0 | `c13c565dd6afed91568e6ec23f7ef94c1bece3f35c4533a8c7998251a635f013` |
| `bc/rgbcx/normal-BC1-opaque.png` | Potted Plant 02, CC0 | `96082a9df2f9f7a1b5adc44fc75010388be01788a028e0b33202a13d8ecd3c3b` |
| `bc/rgbcx/normal-BC1-opaque_alpha.png` | Potted Plant 02, CC0 | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/normal-BC1.dds` | Potted Plant 02, CC0 | `c13c565dd6afed91568e6ec23f7ef94c1bece3f35c4533a8c7998251a635f013` |
| `bc/rgbcx/normal-BC1.png` | Potted Plant 02, CC0 | `96082a9df2f9f7a1b5adc44fc75010388be01788a028e0b33202a13d8ecd3c3b` |
| `bc/rgbcx/normal-BC1_alpha.png` | Potted Plant 02, CC0 | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/normal-BC3.dds` | Potted Plant 02, CC0 | `e960a2b2c410350901ad29ecd75284f6c3da7d547693ffce1e28b9f0660fe699` |
| `bc/rgbcx/normal-BC3.png` | Potted Plant 02, CC0 | `2b0b3867bc0e58470a3f54caf9e68fb5afa0f5a5bf5fa40269e2a7820a9f1b42` |
| `bc/rgbcx/normal-BC3_alpha.png` | Potted Plant 02, CC0 | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/normal-BC4.dds` | Potted Plant 02, CC0 | `1f468214f98485055b33c17be7ade685b0b54ae792ac04f8f0f8ec1a7cb817ad` |
| `bc/rgbcx/normal-BC4.png` | Potted Plant 02, CC0 | `1ab08aa38a1bf697f1b93a815e63b3cc30c91702c7e8dae2c1fd97ea728b130d` |
| `bc/rgbcx/normal-BC4_alpha.png` | Potted Plant 02, CC0 | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/normal-BC5.dds` | Potted Plant 02, CC0 | `0d9ea28e290a9932b7f2e9f68a0827049afba7346fe90bac994ddb4eed5508fc` |
| `bc/rgbcx/normal-BC5.png` | Potted Plant 02, CC0 | `b542afe95b72117ce1987a37f428ff09e1d01389012e1edfb584840c9e3ccebe` |
| `bc/rgbcx/normal-BC5_alpha.png` | Potted Plant 02, CC0 | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/solids-BC1-opaque.dds` | Generated solid grid | `1cb7936ab3e8892aef4ca878eefc0351fec03ab1e98f4db9bebe4cf2267912bd` |
| `bc/rgbcx/solids-BC1-opaque.png` | Generated solid grid | `78b543f767b97d7df171c28d39fa952cb053569c0ad92b22db8e69d56f00558e` |
| `bc/rgbcx/solids-BC1-opaque_alpha.png` | Generated solid grid | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/solids-BC1.dds` | Generated solid grid | `1cb7936ab3e8892aef4ca878eefc0351fec03ab1e98f4db9bebe4cf2267912bd` |
| `bc/rgbcx/solids-BC1.png` | Generated solid grid | `78b543f767b97d7df171c28d39fa952cb053569c0ad92b22db8e69d56f00558e` |
| `bc/rgbcx/solids-BC1_alpha.png` | Generated solid grid | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/solids-BC3.dds` | Generated solid grid | `2f1d20a74ace73281b5f54f3a7bf73fbab0a4a50df44ff95928819de32e64b42` |
| `bc/rgbcx/solids-BC3.png` | Generated solid grid | `9dcc678813e4a0aab150041523591d71b92a7a2877f17c1d5ef8cd0a0fe9fbbe` |
| `bc/rgbcx/solids-BC3_alpha.png` | Generated solid grid | `47b9dbb2c30a794893286aca071add7e846166855883e82cb74171ff8165db59` |
| `bc/rgbcx/solids-BC4.dds` | Generated solid grid | `20c79c065b03013e0d1ad9b7d802aad1de0c41410b473121c81d1ad94d89d043` |
| `bc/rgbcx/solids-BC4.png` | Generated solid grid | `5f08d40bc3d9993477a482f24f15f80543b71452ac3e1444742d9e4c0b6f4b6e` |
| `bc/rgbcx/solids-BC4_alpha.png` | Generated solid grid | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc/rgbcx/solids-BC5.dds` | Generated solid grid | `65f5dc7ddc0b39668223a7ff9bfcd5592254f8aa98933340f2bfab553ac9bf4f` |
| `bc/rgbcx/solids-BC5.png` | Generated solid grid | `b649e7699043a01e6e1b55fc97369edcada1dad023e45068021e3c3bafc78d9c` |
| `bc/rgbcx/solids-BC5_alpha.png` | Generated solid grid | `dd8d5184fa7e9bee674f46e123b21265ffbc53b30df37451c8e9a357b6bdb178` |
| `bc7/albedo-decoded.png` | Potted Plant 02, CC0 | `56e86db6cf955e916fb4c953010944467daa507df9ec1b079b2638a65d9338ef` |
| `bc7/albedo-decoded_alpha.png` | Potted Plant 02, CC0 | `4875000699703b70c2e3462c43ebbeb7f684d0d589b2f1e8421a5ea84536dcf7` |
| `bc7/albedo.dds` | Potted Plant 02, CC0 | `3327c291937e5d3b0ad067fa0f103c434abedfe67b4d2b71525be0a7362c57cc` |
| `bc7/albedo.png` | Potted Plant 02, CC0 | `7c7ff838c4b62515796e0ca6344220b065e92217195b3a59f8f7d9fa6ef609bd` |
| `bc7/cutout-decoded.png` | Potted Plant 02, CC0 | `0e3f4e51ea2fd456d8b617627ec80da2c9b46c8d14b9514ecf775ce9a400296e` |
| `bc7/cutout-decoded_alpha.png` | Potted Plant 02, CC0 | `b0256506379ade9bc66a96038d7fad2cf408307a7a26098afb9cbaed6fcb073b` |
| `bc7/cutout.dds` | Potted Plant 02, CC0 | `7b924601949a1f77093d905e1dcf4e991a7fcbab6dd014b81df5d44db7ec76eb` |
| `bc7/normal-decoded.png` | Potted Plant 02, CC0 | `7fa45be7088c0305cc7c0fa70346f95f58ab0f63f52070727dd75f8288146821` |
| `bc7/normal-decoded_alpha.png` | Potted Plant 02, CC0 | `baa84a3b6f2095c018733a28fb9504c42e2cb7e5165ede1fd864de2a91d9b543` |
| `bc7/normal.dds` | Potted Plant 02, CC0 | `0672939e1e1f89af342cee9d24a3840820201fcb1863c98a7ca8171015f9dde8` |
| `bc7/normal.png` | Potted Plant 02, CC0 | `563e881103952b2a6f7a877612749e25118b491f13786227118431c57f39afb0` |
| `bc7/solids-decoded.png` | Generated solid grid | `30ea787babd67bd009017ff03afaedbe53e13de2ba0a47f65cfc04f7ddc630e3` |
| `bc7/solids-decoded_alpha.png` | Generated solid grid | `df8b29f4c9ce71121c8d8d5f250bba9c6365875a64cbae89bc0d26548b269f8a` |
| `bc7/solids.dds` | Generated solid grid | `f544011dabbd5cb7fd0b4ec3fd7c5e72d682bf33c5d5d1495ac8f2ec1390fef4` |
| `ktx2/plant-leaves.ktx2` | KTX-Software 4.4.2, CC0 source image | `32c1641e92d909e7b9885c336f4bfe2fd03df8df0ca9e41bd13afe2a5b9759a1` |
| `mip/plant-leaves.png` | Potted Plant 02, CC0 | `ddf0f7d813a971fc0d409c3284b27eb833ee3f281ba857b78a1f9865ee0b277f` |
| `icc/LICENSE` | Compact ICC Profiles, CC0 | `469d87b5fa48f8aaf69e25f4fcac3a309c97dbb7d561b917638abdb640e004d9` |
| `icc/sRGB-v4.icc` | Compact ICC Profiles, CC0 | `c56e1685d888f5edb92fe07f2750f387f8fe8e91b32ff8fb0b56bfbbb9458353` |
| `pngsuite-expected.tsv` | PngReference, Apache-2.0 | `b358340684dd13198fb29de580a2d02303f0a85ff6a90ac4b690b507ca36453d` |
| `pngsuite/PngSuite.LICENSE` | PngSuite permission notice | `71e1f5bf865131b5d9996e76a78372146283e5089e50f900ae927a6458b62101` |
| `pngsuite/PngSuite.README` | PngSuite permission notice | `a2853f2be68e460dcb9992819125b74503a01383e79f79a04b971ffa9d248544` |
| `pngsuite/PngSuite.png` | PngSuite permission notice | `6cf3bcd1757bfad2a7ce9c9659d4f609297a0828cafc7c9eddee18c5576ba9e9` |
| `pngsuite/basi0g01.png` | PngSuite permission notice | `9bf1c4610280efecc291361e2b7b026d602d03a7137f476ff84af626bb7b3a62` |
| `pngsuite/basi0g02.png` | PngSuite permission notice | `50ed4ff9c1c80578ae58ead6fb28ea2e44016b5b56a7b3e95c235ec86f97c0d8` |
| `pngsuite/basi0g04.png` | PngSuite permission notice | `0cce4212157dae7c0f71f5f72cef39cecab3347de455da0ace7de83eebd47849` |
| `pngsuite/basi0g08.png` | PngSuite permission notice | `b9300750e7414c9fed68cc7f4f531f5e2cdd2724f50142e8aa3a0070836bece9` |
| `pngsuite/basi0g16.png` | PngSuite permission notice | `d354026bdd0aa6ed7bedea7c92e5eef2ebbd4854848b8a0a48f562cc71bfe80f` |
| `pngsuite/basi2c08.png` | PngSuite permission notice | `b2690d4475cdc39faf5a7d2de20de4e14eb96c6360fa791ec2003b4085ecacde` |
| `pngsuite/basi2c16.png` | PngSuite permission notice | `ae13eba5fabbf7cbe8c01ec4458cdaa7e6bfdfcbd5109e831efaac9f39096027` |
| `pngsuite/basi3p01.png` | PngSuite permission notice | `8e1edfbc0382e0b545c70209271cedead2d530df1ce40f5296f0749226b36006` |
| `pngsuite/basi3p02.png` | PngSuite permission notice | `85f304eaaf6831b2bcc2c08892b947fef52f06337aaf23312d6326e367d73f77` |
| `pngsuite/basi3p04.png` | PngSuite permission notice | `78890ee2c4da71e460b5a1527efe7dc17d673ebe997f49ca1b4dcd7347d21e56` |
| `pngsuite/basi3p08.png` | PngSuite permission notice | `ca103eef7a7c50abc7af9d5ec0dc9fdc07668e2f030adbce226e050dcec9eea3` |
| `pngsuite/basi4a08.png` | PngSuite permission notice | `dfae01a4548e30519157bb51ce29d4de3b35b74288e9568b4d5911de01c6048b` |
| `pngsuite/basi4a16.png` | PngSuite permission notice | `ef7df23ccd912309a4f89ca3c3094bf5ab55add25218e571e51cc6cb11cfad9e` |
| `pngsuite/basi6a08.png` | PngSuite permission notice | `fe70ea20c8447e82abb7bc9dd05344a61a4631cc69e0974378df8f6263af0337` |
| `pngsuite/basi6a16.png` | PngSuite permission notice | `7fdd6bf08f04692bcf06b5c4262e7f76c49d8adb992789fd3f05aa0435645cd8` |
| `pngsuite/basn0g01.png` | PngSuite permission notice | `c8b1364d7771dd2f5a1b2d7d633abcf3f48dafee608558ecd2e5fc98f61894cd` |
| `pngsuite/basn0g02.png` | PngSuite permission notice | `ca172e92d179c77b3d321ad501e452a59bdaafafde8ebd74fd0669c4eae58efc` |
| `pngsuite/basn0g04.png` | PngSuite permission notice | `fb2d42c4c8f5c51590e675994a9b0c718fbf71c80e28142f231cfa7c5b0e26e8` |
| `pngsuite/basn0g08.png` | PngSuite permission notice | `268d061075d1dd2eeec62b31303d09f6998549e1bfb447a5f09c80a2b0978ac3` |
| `pngsuite/basn0g16.png` | PngSuite permission notice | `1a1fe155f40c11d79350b3f84c7eb2b29719037e57073cb7ae2ab9e8323f9360` |
| `pngsuite/basn2c08.png` | PngSuite permission notice | `c90e86090a625661b19960cafdde6e347d6e32d73837aaae533f66dd3f099506` |
| `pngsuite/basn2c16.png` | PngSuite permission notice | `1e1c28ec0ee5da6224404b4005076dd30e2335a1a80c0ca722046a245c4a2b3b` |
| `pngsuite/basn3p01.png` | PngSuite permission notice | `c2d7cd682df5f74506b33a5d70c344aaee248fda79fdfef8e873426fd6f2b75b` |
| `pngsuite/basn3p02.png` | PngSuite permission notice | `0466bb7ed9984cf03b70704564bcffab1df8ec0e8167473ba0f75e4fedce5a8f` |
| `pngsuite/basn3p04.png` | PngSuite permission notice | `e1fc7be978d3149b98533d0076245ae64353b7967290f4204c1282ecb4ec1aba` |
| `pngsuite/basn3p08.png` | PngSuite permission notice | `d58256cd2eb16b5740d4c1403d25ce43d8dd03e270627ab709d2fb141e3d904c` |
| `pngsuite/basn4a08.png` | PngSuite permission notice | `7be24b618bfd437b921ae0caf9341d112338c6290cc62466deb19d2c7a512968` |
| `pngsuite/basn4a16.png` | PngSuite permission notice | `1c92ffd11d2fc89a36f170d0239668436407f5c8e3f8d93483fb3fc6bca361d7` |
| `pngsuite/basn6a08.png` | PngSuite permission notice | `559c594166eb156f461c9beff0f053196730dc998fdb0d2b801c89e6680860a5` |
| `pngsuite/basn6a16.png` | PngSuite permission notice | `8f9d81060aebf4576461403c5057de7f23f73157016b659402b906df805845aa` |
| `pngsuite/bgai4a08.png` | PngSuite permission notice | `dfae01a4548e30519157bb51ce29d4de3b35b74288e9568b4d5911de01c6048b` |
| `pngsuite/bgai4a16.png` | PngSuite permission notice | `ef7df23ccd912309a4f89ca3c3094bf5ab55add25218e571e51cc6cb11cfad9e` |
| `pngsuite/bgan6a08.png` | PngSuite permission notice | `559c594166eb156f461c9beff0f053196730dc998fdb0d2b801c89e6680860a5` |
| `pngsuite/bgan6a16.png` | PngSuite permission notice | `8f9d81060aebf4576461403c5057de7f23f73157016b659402b906df805845aa` |
| `pngsuite/bgbn4a08.png` | PngSuite permission notice | `71d041df5c8949ce07d5e93b3c9f752cefc75ef7326c49df05ae73915f1a755f` |
| `pngsuite/bggn4a16.png` | PngSuite permission notice | `c45de44d3442bd33072d68456541b10e0cc57c5d8bfc809208995d939091eb2d` |
| `pngsuite/bgwn6a08.png` | PngSuite permission notice | `2da3c3efa01bf166958852a104ece92daaede8ffb5e0452a55d40526258a8bf5` |
| `pngsuite/bgyn6a16.png` | PngSuite permission notice | `875bc2b44a4355551c51260def9664da68be1af8c14b82f76173aaf01ddb1929` |
| `pngsuite/ccwn2c08.png` | PngSuite permission notice | `c88909e74e039dd3df829bf24144b487171e53b17f5c5c07cbc08688247d24b5` |
| `pngsuite/ccwn3p08.png` | PngSuite permission notice | `dc365b39d49c287669d837872dd59aef30763a611dfc8c046c481e35e49a390a` |
| `pngsuite/cdfn2c08.png` | PngSuite permission notice | `438018f19c85e582cb586ac7cca2220008ecb7fc70ce50e8f2a76b494c128a20` |
| `pngsuite/cdhn2c08.png` | PngSuite permission notice | `a068eaf1f7040490e08eda3259befb6689849dd0ff8bb4cc03c705d117cb2b9f` |
| `pngsuite/cdsn2c08.png` | PngSuite permission notice | `ee08dfa303a3c09171280fc1821180dc0a4c3591af7e9077e8ce0435642c76d2` |
| `pngsuite/cdun2c08.png` | PngSuite permission notice | `a849d89ba3d92146940d7c56d2fe74c9c3ec96725c7f24eefaf44160a6304de2` |
| `pngsuite/ch1n3p04.png` | PngSuite permission notice | `587a8624228d3f605f475bd751a1f3a97f0bbab590c0ff518bce5da3abcb6f2b` |
| `pngsuite/ch2n3p08.png` | PngSuite permission notice | `e3cace549047c6e5e693b9b135d53f7f9ca5b1088bf30cc408634598ba53758a` |
| `pngsuite/cm0n0g04.png` | PngSuite permission notice | `79ccaf4abe5091e1f65f8a61496363ed3312ebb9ea1aaa98affadac3d98507de` |
| `pngsuite/cm7n0g04.png` | PngSuite permission notice | `127bb50d224ac3ebff36160482a03b9e6686072e86c8ff4cd43e3ce2271b2315` |
| `pngsuite/cm9n0g04.png` | PngSuite permission notice | `774b384d0ad73698e7d93fc5a29976b332c619045e5966276c609b11459a4152` |
| `pngsuite/cs3n2c16.png` | PngSuite permission notice | `bc812de2b83abc9ae2a6d1ae01e91f9090214b9ed8fee1d56cdfea58f4f259d0` |
| `pngsuite/cs3n3p08.png` | PngSuite permission notice | `267104dced0858dd828cdd41edc0e87042c7094c77191565192a67045064b23f` |
| `pngsuite/cs5n2c08.png` | PngSuite permission notice | `028fa49fbba3954c2eba27a4c3607196e87c1dae74192df3b3ad7afe5e0a3f0c` |
| `pngsuite/cs5n3p08.png` | PngSuite permission notice | `a7a4021983d6b22685529cbafb65cd087c9e1af1c5d205c2e13e3efc4ae87b6a` |
| `pngsuite/cs8n2c08.png` | PngSuite permission notice | `d90ddab7313e4e1fd7f20f16a6c546b449697fbcac1a7776298a74896f4662da` |
| `pngsuite/cs8n3p08.png` | PngSuite permission notice | `5bffdb88e307a851f8e85b137a69c59e557a881db816e990061934c0155c894c` |
| `pngsuite/ct0n0g04.png` | PngSuite permission notice | `081d1ec26b4157fbc032b76dc716321420f2d032a425de046557c7842766826d` |
| `pngsuite/ct1n0g04.png` | PngSuite permission notice | `259116f8ecf849d83d824688eb02b4575aed11980f02ab6fb123281c25a6459d` |
| `pngsuite/cten0g04.png` | PngSuite permission notice | `4583e63d1bdfa18b6abb47439dee9a73bed311ed1b0a71d22bed75fe4767832b` |
| `pngsuite/ctfn0g04.png` | PngSuite permission notice | `d0607280c3539a8934c5cfd22788b382cdc31321cdedc75ae8a29e3948580ba6` |
| `pngsuite/ctgn0g04.png` | PngSuite permission notice | `5f4c87f5a8f589d029a908050880ac5d6aed3810e55e75444802d6d3fb27cf33` |
| `pngsuite/cthn0g04.png` | PngSuite permission notice | `8ef799e59871755578e563c5b411bc3895c2f7112c115aaa921b6c04fe255bf2` |
| `pngsuite/ctjn0g04.png` | PngSuite permission notice | `ca91332ecc04e5faac1f39ca4df4996b072a93f3e574e7f4b50d52aafbfe67b6` |
| `pngsuite/ctzn0g04.png` | PngSuite permission notice | `c0765e635a6423ec64f0314400c3df20745c4a4469ffcc323c7b00ba66b4aceb` |
| `pngsuite/exif2c08.png` | PngSuite permission notice | `d04140d74bc60597c47b5aac371a3553d3add9354437bbd8c57007d94e197809` |
| `pngsuite/f00n0g08.png` | PngSuite permission notice | `d055cc0bb505b37c6ecf88a808d71675eca5dd0ee683d70ebc9c0be0e1bb8e57` |
| `pngsuite/f00n2c08.png` | PngSuite permission notice | `0fe92b2aa2da04c885d1dbd85c834716f6cdd946364d97dcd597bb79d9e14427` |
| `pngsuite/f01n0g08.png` | PngSuite permission notice | `956ddaf133e6d9a8d36f1e00604d87fbc2d0295e933bb8caaef517e7d87e5342` |
| `pngsuite/f01n2c08.png` | PngSuite permission notice | `ef072ec6815ebf9b33e0553d2e4e4e7ed6911860a2512c67bcd10a9f0f09b9de` |
| `pngsuite/f02n0g08.png` | PngSuite permission notice | `1f5b49c06ecc2a1756f0423b3de936bd18497866d035ac8eded78a6f17408a2c` |
| `pngsuite/f02n2c08.png` | PngSuite permission notice | `ca4b937b3c587d5c007f193a2eec14dc96b0d23ff7d6aa9004e3badd1af9fe8f` |
| `pngsuite/f03n0g08.png` | PngSuite permission notice | `d0563ae30c6ce7a01eae7a5cdc0ef780175bfa7653888ed93f17bef5fe4b2107` |
| `pngsuite/f03n2c08.png` | PngSuite permission notice | `2d101e3ef4f78a69437034671e93fe11faac0cfc4d44210dcca1b944caa886f7` |
| `pngsuite/f04n0g08.png` | PngSuite permission notice | `fec1a3c53833d0ddefa4486a98934c393cb4335b2dc31da70e6540a4686f1457` |
| `pngsuite/f04n2c08.png` | PngSuite permission notice | `c365c24153cb69fd3c162f00b296ae23a71a1595645d1aeb0ad23af680d7b4be` |
| `pngsuite/f99n0g04.png` | PngSuite permission notice | `8ac0f095d2a943157e820fa121bccde08d5230af1b5830c3041d5f4da3524eba` |
| `pngsuite/g03n0g16.png` | PngSuite permission notice | `3494b914dd1b094afa9a74a89bfa75219030e21af6fca3ed66c9d45032a047e9` |
| `pngsuite/g03n2c08.png` | PngSuite permission notice | `abce774b9624952c2d0c57ff681790ba620cf5616fe7e0ef0600600cdce3c22a` |
| `pngsuite/g03n3p04.png` | PngSuite permission notice | `541389db0c72721c6c49501e1dbf6e32df41b4fcfa318676955e278f3f4332b3` |
| `pngsuite/g04n0g16.png` | PngSuite permission notice | `72350a2d9db2df09b626f1f1dd48061e9c749d471bf19814d2c5c10acbf007e5` |
| `pngsuite/g04n2c08.png` | PngSuite permission notice | `bfd3edfc4d85a43383556a51023533fa3888184aa53a6b43769910782beebfce` |
| `pngsuite/g04n3p04.png` | PngSuite permission notice | `5ea85ebefb58b2ab113fc05bf1cb79ffb068359e3a5620843590a0a7b59bd49a` |
| `pngsuite/g05n0g16.png` | PngSuite permission notice | `be19721d28e0b268af1e29e8190c952b94315bd08899383ae2c91e6dc8c4f889` |
| `pngsuite/g05n2c08.png` | PngSuite permission notice | `74ab5b8477992d65e220eeaff8df466522c1b392fa90c6f9935da5bdb7113c9d` |
| `pngsuite/g05n3p04.png` | PngSuite permission notice | `2f46afd7ec15836b523cbce6965f34d89833b8d777afffaf0f53bce620d5f65e` |
| `pngsuite/g07n0g16.png` | PngSuite permission notice | `9070f843981f765cc8e26a63751be5d58631d85a8a7b4e826358f80e8a679d03` |
| `pngsuite/g07n2c08.png` | PngSuite permission notice | `ca4cd32d222f65fb7beb7c9f40d8b6833b36d552b830ff1a1d67dae73b8ed0d8` |
| `pngsuite/g07n3p04.png` | PngSuite permission notice | `b8e7abeabcfd50b71cca78b6cdff7372310cfc179cd63304c3e904f469b333cb` |
| `pngsuite/g10n0g16.png` | PngSuite permission notice | `a22486acb74ee5f947db3a20b1f314a9dd8aca3339840049ee559f4d676a6b5c` |
| `pngsuite/g10n2c08.png` | PngSuite permission notice | `4ac23729aea109e8f6b1e831448115cf02dcd97559e9403847cbe6dd7e5c7347` |
| `pngsuite/g10n3p04.png` | PngSuite permission notice | `36cc2ea4b5b33cd18e0a01c7de85dbcaf7161d258cd0f2265a90cd835b15cf6d` |
| `pngsuite/g25n0g16.png` | PngSuite permission notice | `1fae707d809296d2cf0d6aa653bead6199644fb1c859558ec7d2d69e709a423a` |
| `pngsuite/g25n2c08.png` | PngSuite permission notice | `9b128cfa1bb417dd99251914d729062621fcea9f346168549b16a75fe030b0f6` |
| `pngsuite/g25n3p04.png` | PngSuite permission notice | `4197a0a25c4f74d42c2285d75b9fabe1eedbed45bc224ff1ec1784f5797e9dbf` |
| `pngsuite/oi1n0g16.png` | PngSuite permission notice | `1a1fe155f40c11d79350b3f84c7eb2b29719037e57073cb7ae2ab9e8323f9360` |
| `pngsuite/oi1n2c16.png` | PngSuite permission notice | `1e1c28ec0ee5da6224404b4005076dd30e2335a1a80c0ca722046a245c4a2b3b` |
| `pngsuite/oi2n0g16.png` | PngSuite permission notice | `142bc4b1e9f8a9e3b0ba3d2c2025e485bf7e76df88f914bf8c9041b4562cc080` |
| `pngsuite/oi2n2c16.png` | PngSuite permission notice | `2c523f138e0ade1bed8f31d59ec0f34b82660b192d6af8b8f395f82b9ba9dabb` |
| `pngsuite/oi4n0g16.png` | PngSuite permission notice | `aa2d77723ba44f654a41a2ab97e01271fe942fecd2f299c0a81da90acb2887ac` |
| `pngsuite/oi4n2c16.png` | PngSuite permission notice | `661220a0ed03ca6d63ec8dcaac738d4a9fd089b491c40dd896267ffb6cf5015d` |
| `pngsuite/oi9n0g16.png` | PngSuite permission notice | `ae70c9effd0d9957a0d42771bc987529a1f3715e068057fae63f0c7e50d5c53a` |
| `pngsuite/oi9n2c16.png` | PngSuite permission notice | `fef98e9bebe6c4046c29f2568f7a735305c8661aa01f9c37a718135e5bc4f941` |
| `pngsuite/pp0n2c16.png` | PngSuite permission notice | `72406b6173ec20dd059e8cea594ef5bc8f81bac5e416e2b53058d2debd51d195` |
| `pngsuite/pp0n6a08.png` | PngSuite permission notice | `d5a6f964a601a5e1815525117c12c32b61e2aa09fd6040776d35f2f7115b7110` |
| `pngsuite/ps1n0g08.png` | PngSuite permission notice | `b321b9ac8f2aa641475b6936365954181726dcb8662dbf641284d82a83cc22a5` |
| `pngsuite/ps1n2c16.png` | PngSuite permission notice | `6c59d673032fe2d04dbd2ea91cc9bc7bebe7d5ab84911f00e36fb28994793576` |
| `pngsuite/ps2n0g08.png` | PngSuite permission notice | `bd2ae1b45fd771aaa8c57dccd183f3834fc9742f6dfc692606865049efb116e5` |
| `pngsuite/ps2n2c16.png` | PngSuite permission notice | `120c62ce9d014f7772c4b38a446991b5bbe6a22ef5ea59239d32e023bc167585` |
| `pngsuite/s01i3p01.png` | PngSuite permission notice | `235eb82f1337e3fcefbdca566a53af3d3523db7588ba3cd7fa5dab19afe48a41` |
| `pngsuite/s01n3p01.png` | PngSuite permission notice | `6a4f6da9fe36d195219ad2beeac1a0423e2ee6de03dfb064a3b6fa31623eb230` |
| `pngsuite/s02i3p01.png` | PngSuite permission notice | `e7d26ab4b31e7066b0674a4374c093967a9f1761b96836aa3dbe624acd73ab52` |
| `pngsuite/s02n3p01.png` | PngSuite permission notice | `f4b324f2b1d013ee77f632e42129c7cd3eca55da846e775e744a1f224ad1efcd` |
| `pngsuite/s03i3p01.png` | PngSuite permission notice | `4513dec80f54ffd04a28834b114254d6e6d66e52e32e0059174474f2fb15d6bc` |
| `pngsuite/s03n3p01.png` | PngSuite permission notice | `4dee297bd7f747f87488509af11a1e1e0531fa67e6e8d0f8ab7f4df7940f0ff3` |
| `pngsuite/s04i3p01.png` | PngSuite permission notice | `918f94f3557e10de91efa680df507c8eafc347fa5023af43037701398128ad0f` |
| `pngsuite/s04n3p01.png` | PngSuite permission notice | `e73c52f764b684ec5133cce11f7f18cc60065acdd308e2c3d871e0a792a1080e` |
| `pngsuite/s05i3p02.png` | PngSuite permission notice | `77fe040e17167f9656afe46cf0031832e635745e4e7f19ba12dee32f5ec03d96` |
| `pngsuite/s05n3p02.png` | PngSuite permission notice | `1b9e244a5c1d6cc9830391fff4eac565ada026d000e60faf7525c8add6bdc726` |
| `pngsuite/s06i3p02.png` | PngSuite permission notice | `cf8d5fdb34c0afd38b1b4745bed6167771767ccdfe847c4d8766f7fcc5c41176` |
| `pngsuite/s06n3p02.png` | PngSuite permission notice | `5caabfc4b147fad5e49e558143faaab91888324240acf45e5db8fc49f7a7f667` |
| `pngsuite/s07i3p02.png` | PngSuite permission notice | `d9874bfad10353a9ea2876ee388c3e7f81f697ed141d0d79c5c2019d62a7a698` |
| `pngsuite/s07n3p02.png` | PngSuite permission notice | `e7d447394f5fa64c27353216af387352a77a1fb534922a2d974e60d965d4e414` |
| `pngsuite/s08i3p02.png` | PngSuite permission notice | `62adf855c6b1e3a007f9dcf3ce2ba244616c089269a511dd939e89a4b0853453` |
| `pngsuite/s08n3p02.png` | PngSuite permission notice | `544fdd476e566e8aef4c98604124ae05acef48be20d1aebb9b6674b08b2abbb6` |
| `pngsuite/s09i3p02.png` | PngSuite permission notice | `f2cf5b3109690704d106a0b22ea079e36064cc6077e1fb9a1ba87397d0bbcca1` |
| `pngsuite/s09n3p02.png` | PngSuite permission notice | `6be8f58b638e7f7114750f5796f66f650db8fb7242a36183850f02117f4eaa65` |
| `pngsuite/s32i3p04.png` | PngSuite permission notice | `a27e0dbf923ef868e7399560b76c23a50b2d8926cddd9775e2bc4e050273f205` |
| `pngsuite/s32n3p04.png` | PngSuite permission notice | `c80d9fc7ded0b7834ec11d0e324540c7be74016b61bc302a1d167218fa35fbf9` |
| `pngsuite/s33i3p04.png` | PngSuite permission notice | `cc6ad98dcf686d92f1165d951f90fac70e568cedb1fcbba33e8890d0e6cdad4d` |
| `pngsuite/s33n3p04.png` | PngSuite permission notice | `998d08e084e3eea288984475bfed0d48ee2d8250e20b96755898b59152e36a34` |
| `pngsuite/s34i3p04.png` | PngSuite permission notice | `83eb2e82eb14ae3c608833ef371a6f472c4c6e63b7e9f4f92f5472f975793b97` |
| `pngsuite/s34n3p04.png` | PngSuite permission notice | `a25451168c0b03ab8f52dcc60c6b9c12bc5df5d55afabe1892b87d0a856bb4a0` |
| `pngsuite/s35i3p04.png` | PngSuite permission notice | `db5988c27ad577de1e494cb50229dc2772678531adde2db84493907eae003e54` |
| `pngsuite/s35n3p04.png` | PngSuite permission notice | `cd99fc4cc69bda1ff8e8697d8b423ae8d9e84a58ba1d2b480751953b6869e3b3` |
| `pngsuite/s36i3p04.png` | PngSuite permission notice | `a36b40927b730a31d60c7818fb4a32e67ace06393cdaa26edc09520b6cee066d` |
| `pngsuite/s36n3p04.png` | PngSuite permission notice | `ebc08f6a1e0918c5d3a9a08e184c23019a3cf90d8843e4b71bf2ae16040b1a84` |
| `pngsuite/s37i3p04.png` | PngSuite permission notice | `565c79404c4b9e46c27edb2f93d7b26b93ec0a0481ab7a21fc405152a21f53ba` |
| `pngsuite/s37n3p04.png` | PngSuite permission notice | `964078b1f3f472268b8ac97a8976b4d1cdb6a47e6243d67eddcb0205e65b9f61` |
| `pngsuite/s38i3p04.png` | PngSuite permission notice | `b107f120ffaffcb949ac4547e0f91555ac681f78c7e68c724e7ceddfd8e5387b` |
| `pngsuite/s38n3p04.png` | PngSuite permission notice | `045b0f5ea35874741bf6cac40f2e63ec8726450ab241475df4b7e9303c39e339` |
| `pngsuite/s39i3p04.png` | PngSuite permission notice | `4b5a6d8c04c8c70e1de3bcb6f7b5cc3ba359b13e28de6f52e21a291d4bc8a937` |
| `pngsuite/s39n3p04.png` | PngSuite permission notice | `2115b6cad0140ea97fe6ec056b47307ef1e8b5c00db5f08707a0572b165e5f08` |
| `pngsuite/s40i3p04.png` | PngSuite permission notice | `48a3f19b5c3b2f7eca17fd34765a2a3e385d770f24c357bc66bd74417eb60a5a` |
| `pngsuite/s40n3p04.png` | PngSuite permission notice | `c4598ea73b1ec015bef7dcfd7f67bc7bfc41546619953d1a92cd9b8657a7033a` |
| `pngsuite/tbbn0g04.png` | PngSuite permission notice | `c5e7eeaffa677bfac002ee968a0423e0fea3be7701d39ccd6a015df1d2d85e40` |
| `pngsuite/tbbn2c16.png` | PngSuite permission notice | `8fcfd031a5b716201854fdab25691feed6cd3ed7b713a51b94e1f43fc63fe0c1` |
| `pngsuite/tbbn3p08.png` | PngSuite permission notice | `8eb43a6020fda8ed7c8c9b88b974ef794ee8452db29212ae7e5c11003bfd76a3` |
| `pngsuite/tbgn2c16.png` | PngSuite permission notice | `49711ee271f96099521b83b75d58ed2f76d42ed46cb3c06656fde2cad697cf59` |
| `pngsuite/tbgn3p08.png` | PngSuite permission notice | `6f798628935a021fe446dce3d62861d1f7369aaf01bad10daa4917c5abccad7d` |
| `pngsuite/tbrn2c08.png` | PngSuite permission notice | `8223d8b0c5f84b149f0c1f0e1f658346e07fcbd03ffc02b2e9eeea1481eb19bf` |
| `pngsuite/tbwn0g16.png` | PngSuite permission notice | `01e86f108b244bdee4d72e384aced8a62369965ca2993ee6ef88f131c647f7d1` |
| `pngsuite/tbwn3p08.png` | PngSuite permission notice | `978b28cec43bd219517083b63661bb30a7b9cdf9fd4476ab4e70844565980d51` |
| `pngsuite/tbyn3p08.png` | PngSuite permission notice | `7b4eb64b4bd7eb36417752873ddaca027ce77a07f474b2af569f4eea1e984111` |
| `pngsuite/tm3n3p02.png` | PngSuite permission notice | `f05e317f64a038123faf96fdbd6fc3ab3eec14e1fc1eb87fd7da4d996be63526` |
| `pngsuite/tp0n0g08.png` | PngSuite permission notice | `a253e055d8cd94049cd95e9392e7aa60f3d5c922a8f0cccb84762b0c5f547545` |
| `pngsuite/tp0n2c08.png` | PngSuite permission notice | `5dced3fde56b950e61ce86f4ad54458336f66389ce8ca68524d4fd8ec546ff5b` |
| `pngsuite/tp0n3p08.png` | PngSuite permission notice | `da40ddb18bd45db32ed03dc89e2250b096d808efe975a88477e4f5a91a4677c9` |
| `pngsuite/tp1n3p08.png` | PngSuite permission notice | `50bc927fe6cf1816454a7c27f8c743734be8db45e37e5ee3ede540f4e895e6c5` |
| `pngsuite/xc1n0g08.png` | PngSuite permission notice | `4059f7e6a1c5bac1801f70e09f9ec1e1297dcdce34055c13ab2703d6d9613c7e` |
| `pngsuite/xc9n2c08.png` | PngSuite permission notice | `e252a0e7df3e794e52ce4a831edafef76e7043d0d8d84019db0f7fd0b30e20f4` |
| `pngsuite/xcrn0g04.png` | PngSuite permission notice | `3c0c2a68dd416a7be79400e0e2ceb358ba3191d5309d4bad9dd04b32ff6d5b60` |
| `pngsuite/xcsn0g01.png` | PngSuite permission notice | `71e4b2826f61556eda39f3a93c8769b14d3ac90f135177b9373061199dbef39a` |
| `pngsuite/xd0n2c08.png` | PngSuite permission notice | `c1287690808e809dc5d4fb89d8a7fd69ed93521f290abd42021ca00a061a1ba4` |
| `pngsuite/xd3n2c08.png` | PngSuite permission notice | `00b53c3bbd0641454521b982bc6f6bcfda7c91f1874cefb3a9bac37d80a1a269` |
| `pngsuite/xd9n2c08.png` | PngSuite permission notice | `16e5b40fb2600db1af20fb79ff715c2869255e2d4bef20702f16534e5dd6a847` |
| `pngsuite/xdtn0g01.png` | PngSuite permission notice | `f9d1fb2a708703518368c392c74765a6e3e5b49dbb9717df3974452291032df9` |
| `pngsuite/xhdn0g08.png` | PngSuite permission notice | `318864720c8fc0dbe4884035f2183cc3bd3d92ec60d447879982942600e9fe2e` |
| `pngsuite/xlfn0g04.png` | PngSuite permission notice | `968fd21abb8acf40fbca90676de3abcb3a6e35b01ba7a3b9190184eafb99c83d` |
| `pngsuite/xs1n0g01.png` | PngSuite permission notice | `776701227c7094dd10b78f508430b8ea4f03471d072096382cbcca628dea1d2b` |
| `pngsuite/xs2n0g01.png` | PngSuite permission notice | `9dd7e93ba9211f0caee09d8f12e37742936c469f45fcad21e577c9f0640cf99e` |
| `pngsuite/xs4n0g01.png` | PngSuite permission notice | `166c8633d116d1c26631cb98f3a75340cf4385fa7ae6a67913bc78e709bcb30d` |
| `pngsuite/xs7n0g01.png` | PngSuite permission notice | `7a380568beeac969908196ac89cd2347c96ac2f26fdc2b8e0314b62c59f0e308` |
| `pngsuite/z00n2c08.png` | PngSuite permission notice | `e4767d3259e1b331c9ece9fb07fc30f385879ac12b3cd0e1cb923f3bfac81dcf` |
| `pngsuite/z03n2c08.png` | PngSuite permission notice | `939abfc6e0a3e349bb5bcd8c4e427a6cdb2c7e0c23a773aefa1c4fc9f07e4cb4` |
| `pngsuite/z06n2c08.png` | PngSuite permission notice | `21652fe42f472acd83dcb207806add5737db0020b21d6b38b0a00be3e9e37990` |
| `pngsuite/z09n2c08.png` | PngSuite permission notice | `98d90a7e61aa1a9ac9d99af44dd25c70cd5a7b4a11a85da60f82923e18a78f9f` |

BC6H mode witnesses are assembled directly in `Bc6Test`. The seeded binary16 digests cover 100,000 blocks per sign. `bc/bc6h-reference.tsv` records one encoded block and its unmodified Compressonator RGBA16F bytes for every wire tag and sign. `Bc6Witnesses.java` selects the first exactly agreeing block per tag from the external random run. The full 2K corpus stays outside Git. [Reference and conformance checks](../../../../tools/texture-compare/README.md#bc6h-conformance)
