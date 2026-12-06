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

## BC7

BC7 retains its M1 partition, refinement and alpha budgets. [BC7 search, budgets and fixtures](bc7-encoder.md)
