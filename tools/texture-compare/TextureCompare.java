import java.lang.foreign.MemorySegment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.dynamisengine.texture.bc.*;

/** Format-specific quality, determinism and elapsed-time measurements on the pinned corpus. */
public final class TextureCompare {
  public static void main(String[] args) throws Exception {
    if (args.length < 2) {
      throw new IllegalArgumentException("usage: FORMAT encode|time|determinism CORPUS ROOT QUALITY THREADS [image]");
    }
    if (args[0].equalsIgnoreCase("bc7")) {
      String[] forwarded = Arrays.copyOfRange(args, 2, args.length);
      switch (args[1]) {
        case "compare" -> Compare.main(forwarded);
        case "java" -> JavaRuns.main(forwarded);
        case "native" -> NativeRuns.main(forwarded);
        case "build" -> Bc7Compare.main(forwarded);
        default -> throw new IllegalArgumentException("bc7 compare|java|native|build");
      }
      return;
    }
    if (args.length < 6 || args.length > 7) {
      throw new IllegalArgumentException("FORMAT encode|time|determinism CORPUS ROOT QUALITY THREADS [image]");
    }
    String format = args[0].toUpperCase(Locale.ROOT);
    String action = args[1];
    if (!List.of("encode", "time", "determinism").contains(action)) {
      throw new IllegalArgumentException(action);
    }
    Path root = Files.createDirectories(Path.of(args[3]).resolve("java"));
    var quality = BlockQuality.valueOf(args[4].toUpperCase(Locale.ROOT));
    int cores = Runtime.getRuntime().availableProcessors();
    int threads = switch (args[5]) {
      case "all" -> cores;
      case "one" -> 1;
      default -> Integer.parseInt(args[5]);
    };
    var hashes = Files.readAllLines(TextureInputs.HASHES);
    for (var entry : Corpus.verify(TextureInputs.MANIFEST, Path.of(args[2]))) {
      if (args.length == 7 && !entry.name().equals(args[6])) {
        continue;
      }
      for (var input : TextureInputs.derive(entry)) {
        if (!input.stem().startsWith(format + "-")) {
          continue;
        }
        input.verify(hashes);
        var image = input.image();
        var policy = input.alpha() ? AlphaPolicy.PRESERVE : AlphaPolicy.NONE;
        String stem = input.stem() + "-" + quality;
        System.out.println(stem);
        if (action.equals("determinism")) {
          String first = null;
          for (int workers : new int[]{1, 2, 8, cores}) {
            var block = BlockEncoder.encode(image, input.format(), new BlockSettings(quality, policy, workers));
            String hash = sha(block);
            System.out.println(stem + " threads=" + workers + " sha256=" + hash);
            if (first != null && !hash.equals(first)) {
              throw new IllegalStateException("worker-dependent result for " + stem);
            }
            first = hash;
          }
          continue;
        }
        var settings = new BlockSettings(quality, policy, threads);
        boolean timed = action.equals("time");
        if (timed) {
          if (System.getenv("DYNAMISGPU_BENCHMARK_LOCK_FD") == null) {
            throw new IllegalStateException("timing requires the shared lock");
          }
          Path elapsed = root.resolve(stem + "-" + args[5] + ".seconds");
          if (Files.isRegularFile(elapsed) && Files.isRegularFile(root.resolve(stem + ".blocks"))) {
            continue;
          }
          TimingLoad.awaitIdle(root, stem + "-" + args[5]);
        }
        long[] samples = new long[7];
        MemorySegment blocks = null;
        for (int i = timed ? -3 : 6; i < 7; i++) {
          long start = timed ? System.nanoTime() : 0;
          blocks = BlockEncoder.encode(image, input.format(), settings);
          if (timed && i >= 0) {
            samples[i] = System.nanoTime() - start;
          }
        }
        byte[] encoded = blocks.toArray(CorpusImage.BYTE);
        Path payload = root.resolve(stem + ".blocks");
        if (timed && Files.isRegularFile(payload)) {
          if (!Arrays.equals(encoded, Files.readAllBytes(payload))) {
            throw new IllegalStateException("worker-dependent bytes: " + stem);
          }
        } else {
          Path pending = Files.createTempFile(root, stem, ".blocks.tmp");
          Files.write(pending, encoded);
          Files.move(pending, payload, StandardCopyOption.ATOMIC_MOVE);
        }
        if (timed) {
          String prefix = stem + "-" + args[5];
          Files.writeString(root.resolve(prefix + ".samples-ns"), Arrays.toString(samples));
          Arrays.sort(samples);
          Path tmp = Files.createTempFile(root, prefix, ".tmp");
          Files.writeString(tmp, Double.toString(samples[3] / 1e9));
          Files.move(tmp, root.resolve(prefix + ".seconds"), StandardCopyOption.ATOMIC_MOVE);
        }
      }
    }
  }

  static String sha(MemorySegment data) throws Exception {
    var digest = MessageDigest.getInstance("SHA-256");
    digest.update(data.asByteBuffer());
    return HexFormat.of().formatHex(digest.digest());
  }
}
