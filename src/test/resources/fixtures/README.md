Warning: truncated output (original token count: 11868)
Total output lines: 365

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
| `bc/amd/albedo-BC1-alpha-decoded.dds` | Potted Plant 02, CC0 | `aa38b690326684a93ba302ae7fdacf7f6b61144b54dbcdac94e4797d62e891cb` |
| `bc/amd/albedo-BC1-alpha.dds` | Potted Plant 02, CC0 | `c0eca643362ecc7efcacc3f4b604f7c5ac171cab9d59399a7eff7b4cf5ddf92a` |
| `bc/amd/albedo-BC1-decoded.dds` | Potted Plant 02, CC0 | `7fa6553ddd919373e8b476061b29fa3c71c8b3f420aeef533311c8abf8cff36c` |
| `bc/amd/albedo-BC1.dds` | Potted Plant 02, CC0 | `272c02400e967c3f3cfc5f6da8b87af6183110c8eda522b897a84b3572b05e76` |
| `bc/amd…8068 tokens truncated…18cc60065acdd308e2c3d871e0a792a1080e` |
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

BC6H mode witnesses are assembled directly in `Bc6Test`. The seeded binary16 digests cover 100,000 blocks per sign. The full 2K corpus stays outside Git. [Reference and conformance checks](../../../../tools/texture-compare/README.md#bc6h-conformance)
