# PNG and ICC fixtures

**PngSuite** is Willem van Schaik’s 2017-07-19 distribution, including its logo, original README and permission notice. The archive SHA-256 is `f9b919cbc2dbca6284941c50adbe23294e3d6fb1d005a06ef5686835c7d2de60`. [Upstream archive](http://www.schaik.com/pngsuite/PngSuite-2017jul19.zip)

**ICC** uses the CC0 sRGB-v4 profile from Compact ICC Profiles. The distribution includes its CC0 dedication in `icc/LICENSE`. [Upstream profile](https://github.com/saucecontrol/Compact-ICC-Profiles/blob/ca0a34b4047e3ebdefc0196759a4d88b85b104b4/profiles/sRGB-v4.icc)

**Regression hashes** cover canonical straight RGBA16 in row-major order, with big-endian components. Regenerate from the independent reference after test compilation with `java -cp target/classes:target/test-classes org.dynamisengine.texture.decode.PngReference`. The TSV contains one filename and SHA-256 per line. For `tbbn0g04.png`, the reference derives alpha from the original 4-bit sample and the PNG transparency key. Hand-built PNGs and ICC profiles are generated in Java in the test suite.

**Leaf cut-out** is a 128×128 crop at (0, 768) of Rico Cilliers’ CC0 *Potted Plant 02*. RGB comes from the 1K leaf diffuse PNG; alpha is the 1K leaf opacity sample scaled to 8 bits. Source SHA-256 values are `c664ad56c2117d82ea3b6907d0e6554f1d627da05e0f3e28f71e31bea98c667f` (diffuse) and `af56887c4a14b1ace924906529ee56d46ad102e0738bcdf53569a57ce1a56bd1` (opacity). [Asset and artist](https://polyhaven.com/a/potted_plant_02) · [License](https://polyhaven.com/license)

**BC7 reference.** The 64×64 albedo and OpenGL tangent-space normal crops start at (256, 320) in Potted Plant 02’s 1K pot maps. Scale each stored 16-bit sample to eight bits with nearest rounding. The source PNGs have SHA-256 `8988e4ce4d985162e5753b9864eb0971c72532d6f1e9914a513b04570a5b3449` and `ca1e14ed985c58c4a3f64b48d1f9efd51e407e8e99eafa6d92ccab3e8de664b1`, respectively. [Albedo source](https://dl.polyhaven.org/file/ph-assets/Models/png/1k/potted_plant_02/potted_plant_02_pot_diff_1k.png) · [Normal source](https://dl.polyhaven.org/file/ph-assets/Models/png/1k/potted_plant_02/potted_plant_02_pot_nor_gl_1k.png)

Generate the inputs with `java tools/bc7-compare/FixtureInputs.java DIR DIFFUSE.png NORMAL.png` and copy `mip/plant-leaves.png` to `DIR/cutout.png`. The generator fills 15,000 blocks with the 17³ RGB cube at three alpha codes, 256 opaque grays and five final white padding blocks. In that directory, run the pinned Linux executable as `bc7enc -U -u6 NAME.png NAME.dds NAME-decoded.png` for albedo, cutout, normal and solids. The executable writes decoded RGB and a separate grayscale RGB image containing decoded alpha. The tests read both. [Reference build and versions](../../../../tools/bc7-compare/README.md)

**KTX2 reference** was created from the CC0 leaf crop with the release binary from KTX-Software 4.4.2. Reproduce it from the root of this repository.

```text
ktx create --format R8G8B8A8_SRGB --assign-tf srgb --generate-mipmap src/test/resources/fixtures/mip/plant-leaves.png src/test/resources/fixtures/ktx2/plant-leaves.ktx2
```

| Path | Source and license | SHA-256 |
|---|---|---|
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
