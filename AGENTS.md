# Repository Guidelines

## Project structure and scope

DynamisTexture is a planned Layer 2 Java library that cooks source images into GPU-ready KTX2 textures. Start with [README.md](README.md) for its place in Dynamis and [the charter](docs/charter.md) for implementation scope and acceptance criteria. Keep plans, work orders, and reviews in `docs/`.

Follow the [roadmap](docs/dynamistexture-roadmap.md) and [M1 work order](docs/dynamistexture-m1-work-order.md). Use `src/main/java/` for library code, `src/test/java/` for tests, and `src/test/resources/fixtures/` for documented fixtures. KTX2 is the handoff to the renderer. DynamisGPU owns upload and residency.

## Build and development commands

Use Maven 3.9+ with JDK 25, without `--enable-preview` or incubator modules. Install the pinned parent bundle as shown in the verification workflow. Run these commands from the repository root.

- `mvn test` runs the unit tests.
- `mvn verify` builds the library and runs the configured checks through Maven’s verify phase.

## Style and naming

Use `org.dynamisengine.texture` as the Java module name and root package. Write library code, tests, generators, comparison tools and packaging tools in Java. Rule 5 lists the permitted external tools and workflow exceptions. Mirror production packages in JUnit 5 tests and name test classes after the behavior under test, for example `PngDecoderTest.java`. Checkstyle reports against Google style. SpotBugs gates high-priority findings, and Javadoc warnings fail verification.

## Testing and fixtures

Check PNG decoding against PngSuite. For the first milestone, cook a PNG with a full, sRGB-correct mip chain, validate the BC7 output with `ktx validate output.ktx2`, and report quality and speed against bc7enc_rdo. Record each fixture’s license. If redistribution is restricted, load the fixture at test time and report a skipped test when it is absent.

## Commits and pull requests

Follow the recent documentation commit’s pattern, for example `docs: describe KTX2 fixture licensing`. Use a short, imperative subject. In a pull request, link the relevant charter section or work item, summarize the change, and give the commands and results that demonstrate its acceptance criteria.
