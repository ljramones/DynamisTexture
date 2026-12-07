# Cook versions

Each digest covers the complete KTX2 file produced by the named `CookGoldenTest` case, including its writer metadata. Version 1 shipped in 0.1.0. The version 2 column records 0.2.0 with Q24 mips and material-slot formats. Version 3 records the BC1–BC3 endpoint tie-break and the new writer string for every format. The per-level quality floors are in the test.

| Case | Version 1 SHA-256 | Version 2 SHA-256 | Version 3 SHA-256 |
|---|---|---|---|
| albedo | `9d524df2d0e25d2965faa633ec5573f3c5251ed41e9b8ce9f9a154c1b03e41cb` | `702f244cbdb932561efb01c9f53b9505d870b412dea005ec547eb9360a757280` | `64936a70b3ff2178dcdfb3cd362e594d873bde4847ed49ceb6b77a73608141ca` |
| cutout | `c0834d78850ee2663f4758431aba2d39d01ae0be588d5b45df313049fcab0dbb` | `5726e0a6e55625b5199a625ee228f746ccb76cb78e0fa765aa46b69c0e808255` | `846c5957dab8ba5d05cadfd95d2e23c54fb2c64837cfeedcf57b432872a5b0c0` |
| normal | `b6c3361bcb2464e6ae10fa9f7119f7f7495c274198e84b7355275a4cc5b346d3` | `8cff533775f8185b266b2abb35854941ae83a4dd84b8a1a5d43998940fb553ed` | `4ea333661097a8d53f21388bb02eee706d280ab2a3eaada67bc949d2536b24dc` |
| roughness | `41364ddda2a0611fdc63acc1ecd4cde1c2ecbe1adf50b71a2cedbbd2fab25dcc` | `b02d32bbde1c3b8aaf658a0ef39dd41129c83d51105b17d9a78dee880ad57fa9` | `5fa2d259d12ae0abc400f10c2576b84488368a6992e79dbf0bf70497b9e9bb31` |
| odd | `eb5aefb1723056f7a6aa676e3276fe6803bf13895fec78f045758a171fd73047` | `3efcdeb67e8e78278d5237938515c04fabc524f5ff69341806e4b716bfc5820d` | `a244ee0cfcd83257ded5bdabdc769d7d75770cdafeca68a19437eef36df3670f` |
| leaf-bc1 | — | `3eda3fe367cda0369725e33b69873f9ccbe76c079c6d59b0bf2bcc38d2e0a997` | `6c4d704d5717678ad3e76efc656c5eec784b8c1f987487a0665a9b4c5fded361` |
| gradient-bc3 | — | `77aee8d447478a4e8065812162f0f2ef3d396fb0cfb87f9ef7f5912bca34866f` | `878c613749c2fffb056e42a631d479e4da86fa4614f3924cf73f1bd4daf69445` |
