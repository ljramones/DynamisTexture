import java.io.PrintWriter;
import java.lang.foreign.MemorySegment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.dynamisengine.texture.bc.*;

/** Score Java or external outputs on the same verified inputs and emit machine-readable rows. */
public final class TextureReport {
  public static void main(String[] args) throws Exception {
    if (args.length != 7) {
      throw new IllegalArgumentException("usage: FORMAT CORPUS ROOT java|rgbcx|amd SETTING quality|one|all CSV");
    }
    String format = args[0].toUpperCase(Locale.ROOT);
    Path root = Path.of(args[2]);
    boolean ours = args[3].equals("java");
    boolean timed = !args[5].equals("quality");
    if (args[3].equals("amd") && timed) {
      throw new IllegalArgumentException("Docker reference supplies quality only");
    }
    var times = new ArrayList<Double>();
    var hashes = Files.readAllLines(TextureInputs.HASHES);
    try (var out = new PrintWriter(Files.newBufferedWriter(Path.of(args[6])))) {
      out.println("image,format,encoder,setting,threads,metric,gate,psnr8,ssim,source_coverage,decoded_coverage,"
          + "opaque_changed,binary_blocks_changed,max_component_error,nvidia_rgb_psnr,amd_rgb_psnr,"
          + "angle_mean,angle_p99,angle_max,four_colour,three_colour,three_colour_black,seconds,process_wall_s,encode_cpu_s,matched_one_overhead_s,opaque_texel_rgb_psnr,all_texel_rgb_psnr");
      for (var entry : Corpus.verify(TextureInputs.MANIFEST, Path.of(args[1]))) {
        for (var input : TextureInputs.derive(entry)) {
          if (!input.stem().startsWith(format + "-")) {
            continue;
          }
          input.verify(hashes);
          String stem = input.stem() + "-" + args[3] + "-" + args[4] + "-";
          var vk = BlockEncoder.vkFormat(input.format(), input.image(),
              input.alpha() ? AlphaPolicy.PRESERVE : AlphaPolicy.NONE);
          MemorySegment blocks;
          if (ours) {
            blocks = MemorySegment.ofArray(Files.readAllBytes(root.resolve("java/" + input.stem()
                + "-" + args[4] + ".blocks")));
          } else {
            var dds = ReferenceDds.read(root.resolve("ref/" + stem + args[5] + ".dds"));
            boolean dxgiBc1 = input.format() == BlockFormat.BC1 && dds.format().value() == 133;
            if ((!dxgiBc1 && dds.format() != vk) || dds.width() != CorpusImage.SIZE || dds.height() != CorpusImage.SIZE) {
              throw new IllegalArgumentException("wrong DDS for " + stem);
            }
            blocks = dds.blocks();
          }
          int w = CorpusImage.SIZE;
          byte[] pixels = BlockDecoder.decode(vk, blocks, w, w).pixels().toArray(CorpusImage.BYTE);
          List<String> fields = new ArrayList<>(List.of(entry.name(), format, args[3], args[4], args[5]));
          long[] histogram = new long[3];
          boolean cutout = input.format() == BlockFormat.BC1 && input.alpha();
          String allTexelRgb = "", opaqueTexelRgb = "";
          if (input.channels() < 4) {
            var quality = TextureMetrics.scalar(input, pixels);
            fields.addAll(List.of("exact_SSE_x1225", Long.toString(TextureMetrics.exact(input, blocks)),
                number(quality.psnr()), number(quality.ssim()), "", "", "", "", "", "", ""));
          } else {
            if (ours) {
              verifyColourAlpha(input, pixels);
            }
            var m = Metrics.measure(input.pixels(), pixels, w, w);
            boolean rgba = input.format() == BlockFormat.BC2 || input.format() == BlockFormat.BC3;
            double rgb = cutout ? rgbPsnr(input.pixels(), pixels, true) : m.rgbPsnr();
            boolean maskChanged = cutout && m.binaryBlocksChanged() != 0;
            if (cutout) {
              opaqueTexelRgb = maskChanged ? "" : number(rgb);
              allTexelRgb = number(m.rgbPsnr());
            }
            String metric = maskChanged ? "ignores alpha" : rgba ? "RGBA" : cutout ? "RGB_opaque" : "RGB";
            fields.addAll(List.of(metric, maskChanged ? "" : number(rgba ? m.rgbaPsnr() : rgb),
                maskChanged ? "" : number(rgb), number(m.ssim()), number(m.sourceCoverage()), number(m.decodedCoverage()),
                Long.toString(m.opaqueChanged()), Long.toString(m.binaryBlocksChanged()), Integer.toString(m.maxError())));
            for (var model : ColourModels.Model.values()) {
              if (maskChanged) {
                fields.add("");
              } else {
                var alternate = ColourModels.decode(blocks, w, w, input.format(), model);
                fields.add(number(rgbPsnr(input.pixels(), alternate, cutout)));
              }
            }
            int bytes = vk.blockBytes();
            for (long p = 0; p < blocks.byteSize(); p += bytes) {
              long word = blocks.get(TextureMetrics.LE, p + bytes - 8);
              int a = (int) word & 65535, b = (int) (word >>> 16) & 65535;
              int indices = (int) (word >>> 32);
              boolean black = !input.alpha() && (indices & (indices >>> 1) & 0x55555555) != 0;
              if (ours && bytes == 16 && (a < b || (a == b && indices != 0))) {
                throw new IllegalStateException("invalid BC2/3 endpoint order at " + p);
              }
              histogram[bytes == 16 || a > b ? 0 : black ? 2 : 1]++;
            }
          }
          if (input.category().equals("normal") && input.channels() >= 2) {
            var a = TextureMetrics.angles(CorpusImage.pixels(entry.path()), pixels, input.channels(), input.signed());
            fields.addAll(List.of(number(a.mean()), number(a.p99()), number(a.max())));
          } else {
            fields.addAll(List.of("", "", ""));
          }
          for (long count : histogram) {
            fields.add(input.channels() == 4 ? Long.toString(count) : "");
          }
          if (timed) {
            var nativeTime = ours ? null : NativeTime.raw(root.resolve("ref"), stem, args[5]);
            double seconds = ours ? Double.parseDouble(Files.readString(root.resolve("java/" + input.stem()
                + "-" + args[4] + "-" + args[5] + ".seconds")))
                : nativeTime.encodeSeconds();
            fields.add(number(seconds));
            times.add(seconds);
            fields.addAll(ours ? List.of("", "", "") : List.of(number(nativeTime.processSeconds()),
                number(nativeTime.cpuSeconds()), number(nativeTime.overheadSeconds())));
          } else {
            fields.addAll(List.of("", "", "", ""));
          }
          fields.add(opaqueTexelRgb);
          fields.add(allTexelRgb);
          out.println(String.join(",", fields));
        }
      }
      if (out.checkError()) {
        throw new java.io.IOException("could not write " + args[6]);
      }
    }
    if (timed) {
      times.sort(Double::compare);
      int n = times.size();
      System.out.println("median seconds per image: " + (times.get((n - 1) / 2) + times.get(n / 2)) / 2);
    }
  }

  private static void verifyColourAlpha(TextureInputs input, byte[] pixels) {
    if (input.format() == BlockFormat.BC3) {
      CorpusImage.verifyAlpha(input.pixels(), pixels, input.alpha());
      return;
    }
    for (int i = 3; i < pixels.length; i += 4) {
      int a = input.pixels()[i] & 255;
      int expected = input.format() == BlockFormat.BC2 ? 17 * ((a * 15 + 127) / 255) : a;
      if ((pixels[i] & 255) != expected) {
        throw new IllegalStateException(input.stem() + " alpha contract failed at texel " + i / 4);
      }
    }
  }

  private static String number(double x) {
    return Double.toString(x);
  }

  private static double rgbPsnr(byte[] a, byte[] b, boolean opaqueOnly) {
    long error = 0, samples = 0;
    for (int i = 0; i < a.length; i += 4) {
      if (opaqueOnly && (a[i + 3] & 255) != 255) continue;
      samples += 3;
      for (int c = 0; c < 3; c++) {
        int d = (a[i + c] & 255) - (b[i + c] & 255);
        error += d * d;
      }
    }
    return 10 * StrictMath.log10(65025.0 * samples / error);
  }
}
