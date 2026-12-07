import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Scores a Java BEST variant against the fixed M2 references, one gap per gated image. */
public final class HardwareGate {
  private record Key(String format, String image, String encoder, String setting) {}

  private static Map<Key, Map<String, String>> read(Path csv) throws Exception {
    var lines = Files.readAllLines(csv);
    String[] names = lines.getFirst().split(",");
    var rows = new LinkedHashMap<Key, Map<String, String>>();
    for (String line : lines.subList(1, lines.size())) {
      String[] values = line.split(",", -1);
      if (values.length != names.length) throw new IllegalArgumentException("invalid row in " + csv);
      var row = new LinkedHashMap<String, String>();
      for (int i = 0; i < names.length; i++) row.put(names[i], values[i]);
      var key = new Key(row.get("format"), row.get("image"), row.get("encoder"), row.get("setting"));
      if (rows.put(key, row) != null) throw new IllegalArgumentException("duplicate " + key);
    }
    return rows;
  }

  public static void main(String[] args) throws Exception {
    if (args.length != 2) throw new IllegalArgumentException("M2 milestone CSV and variant directory");
    var refs = read(Path.of(args[0]));
    Path dir = Path.of(args[1]);
    var output = new ArrayList<String>();
    output.add("format,image,ideal_metric,java_ideal,java_rgb,java_nvidia_rgb,java_amd_rgb,"
        + "ideal_gap,nvidia_rgb_gap,amd_rgb_gap");
    for (String f : List.of("BC1", "BC2", "BC3")) {
      var java = read(dir.resolve(f + "-java-BEST.csv"));
      var gaps = new LinkedHashMap<String, List<Double>>();
      for (String metric : List.of("ideal", "NVIDIA", "AMD")) gaps.put(metric, new ArrayList<>());
      if (java.size() != (f.equals("BC1") ? 10 : 4)) throw new IllegalArgumentException("missing " + f + " inputs");
      for (var entry : java.entrySet()) {
        var key = entry.getKey();
        var row = entry.getValue();
        if (!key.format.equals(f) || !key.encoder.equals("java") || !key.setting.equals("BEST")) {
          throw new IllegalArgumentException("expected Java BEST: " + key);
        }
        String image = key.image;
        String prefix = String.join(",", f, image, row.get("metric"), row.get("gate"), row.get("psnr8"),
            row.get("nvidia_rgb_psnr"), row.get("amd_rgb_psnr"));
        if (f.equals("BC2") || f.equals("BC1") && (image.equals("fern") || image.equals("grass"))) {
          output.add(prefix + ",,,");
          continue;
        }
        var nativeRow = refs.get(new Key(f, image, "rgbcx", "L18"));
        var amd = refs.get(new Key(f, image, "amd", f.equals("BC1") ? "s0r2" : "s0"));
        double ideal = Math.max(number(nativeRow, "gate"), number(amd, "gate")) - number(row, "gate");
        double nvidia = number(nativeRow, "nvidia_rgb_psnr") - number(row, "nvidia_rgb_psnr");
        double amdGap = number(nativeRow, "amd_rgb_psnr") - number(row, "amd_rgb_psnr");
        gaps.get("ideal").add(ideal);
        gaps.get("NVIDIA").add(nvidia);
        gaps.get("AMD").add(amdGap);
        output.add(prefix + "," + ideal + "," + nvidia + "," + amdGap);
      }
      if (f.equals("BC2")) continue;
      for (var metric : gaps.entrySet()) {
        var values = metric.getValue().stream().mapToDouble(Double::doubleValue).sorted().toArray();
        int n = values.length;
        if (n != (f.equals("BC1") ? 8 : 4)) throw new IllegalStateException("wrong gate count");
        double mean = metric.getValue().stream().mapToDouble(Double::doubleValue).average().orElseThrow();
        double median = (values[(n - 1) / 2] + values[n / 2]) / 2;
        double max = values[n - 1];
        System.out.printf(Locale.ROOT, "%s,%s,%d,%.6f,%.6f,%.6f,%s%n", f, metric.getKey(), n,
            median, mean, max, mean <= 0.1 && max <= 0.3 ? "PASS" : "FAIL");
      }
    }
    Files.write(dir.resolve("hardware-gaps.csv"), output);
  }

  private static double number(Map<String, String> row, String column) {
    double value = Double.parseDouble(row.get(column));
    if (!Double.isFinite(value)) throw new IllegalArgumentException("invalid PSNR for " + row);
    return value;
  }
}
