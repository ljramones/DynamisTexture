# Block encoder search

## BC4 and BC5

BC4 encodes one plane. BC5 runs the same search independently for R and G. Only valid texels contribute to the objective. Signed input −128 represents −127. The encoder searches endpoints in [−127,127] for SNORM and [0,255] for UNORM. BC4 and BC5 ignore the alpha policy. See the [wire layouts and interpolation formulas](bc-formats.md).

The objective is the sum of squared distances to the **exact** palette entries. Multiplying every source and palette value by 35 makes both fifths and sevenths integral. A block's scaled SSE fits in a signed 32-bit integer. The largest possible sum is 16 × (255 × 35)². Decoding the chosen block to eight bits can round an interpolant, so decoded PSNR measures a different quantity.

| Quality | Scalar search |
|---|---|
| FAST | Try the source extrema in both modes. Also try the six-value palette fitted to the interior extrema, since this mode includes both domain limits. |
| BALANCED | Add a ±2 neighbourhood around the eight-value extrema and six-value interior extrema. |
| BEST | Start with the BALANCED incumbent. Search the full two-dimensional endpoint domain in both modes. |

For BEST, each aligned rectangle of endpoint pairs stores the minimum attainable absolute error for each possible source code. Squaring these minima and weighting by source frequency gives a lower bound for the whole rectangle. Each texel may independently attain its minimum at a different endpoint pair, so no pair in the rectangle can beat that bound. Discard a rectangle when its bound reaches the incumbent. At a 4×4 leaf, test every remaining pair. A zero-error incumbent is already optimal. Equal scores keep the first pair encountered. All search state that depends on an input block belongs to its worker.

## BC1, BC2 and BC3 colour

The objective is RGB squared error in stored codes, with equal channel weights. BC1 PRESERVE removes transparent texels from the colour fit, requires binary source alpha, and reserves selector 3 in three-colour mode for transparent texels. All opaque texels retain alpha 255. Under NONE every source texel must be opaque, and the RGB variant can use entry 3 as opaque black. BC2 and BC3 always fit the four-colour palette. They store the larger RGB565 word first, or use selector zero throughout if both words are equal.

For a solid colour, precomputed tables give the lowest component error and the two endpoint codes for each selector and endpoint relationship (less, equal, greater). Combine the three components subject to the unsigned RGB565 word order. Each component table breaks equal-error ties by the distance between the expanded endpoints, then by the original code order. Solid fitting and subsequent searches choose the equal-error pair with the smallest maximum RGB channel distance. The original traversal order breaks remaining ties. Indexed palette fitting retains the global solid-colour error minimum. [Hardware decoder measurements](benchmarks/bc-colour-2026-12-07.md)

| Quality | Nonuniform colour search |
|---|---|
| FAST | Order the valid texels along their principal colour axis and try the projected extrema in each legal mode. |
| BALANCED | Also seed with the optimally encoded mean colour, fit ordered clusters on a coarse grid of split positions and refine endpoints by least squares against the selected indices. |
| BEST | Evaluate every contiguous split of the axis ordering into three or four palette clusters, refine, then search ±1 on each of the six endpoint components until no neighbour improves the score. |

Ordering uses six fixed power iterations and a stable sort. Cluster sums give the continuous least-squares endpoints. An assignment whose minimum continuous residual exceeds the incumbent residual plus the maximum palette-rounding allowance cannot improve its assigned error. Candidate endpoints are quantized to RGB565 and texels choose their closest palette entry. Three-colour black can be excluded from the endpoint fit while remaining in the final score. The final neighbourhood tests simultaneous changes to both endpoints. The sum of independent per-channel minima bounds each candidate from below.

BC2 quantizes alpha to the nearest four-bit value under PRESERVE. BC3 reuses the scalar search on alpha at the same quality. An opaque or binary block attains zero alpha error in its initial endpoint search. Both formats write constant full alpha under NONE.

## BC7

BC7 retains its M1 partition, refinement and alpha budgets. [BC7 search, budgets and fixtures](bc7-encoder.md)
