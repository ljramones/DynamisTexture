import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Evaluates the M2 gates and prints per-setting medians from the combined per-image curves. */
public final class MilestoneGates {
  private record Key(String format, String image, String encoder, String setting) {}
  private record Row(Map<String, Integer> columns, String[] fields) {
    String get(String name) { return fields[columns.get(name)]; }
    double number(String name) { return Double.parseDouble(get(name)); }
    long error() { return Long.parseLong(get("gate")); }
    Key key() { return new Key(get("format"), get("image"), get("encoder"), get("setting")); }
  }

  public static void main(String[] args) throws Exception {
    if (args.length != 1) throw new IllegalArgumentException("usage: milestone.csv");
    var lines = Files.readAllLines(Path.of(args[0]));
    var columns = new LinkedHashMap<String, Integer>();
    for (String column : lines.getFirst().split(",")) columns.put(column, columns.size());
    var data = new LinkedHashMap<Key, Row>();
    var curves = new LinkedHashMap<String, List<Row>>();
    for (String line : lines.subList(1, lines.size())) {
      var row = new Row(columns, line.split(",", -1));
      if (row.fields.length != columns.size() || data.put(row.key(), row) != null) {
        throw new IllegalArgumentException("malformed or duplicate curve row: " + line);
      }
      String series = String.join(",", row.get("format"), row.get("encoder"), row.get("setting"));
      curves.computeIfAbsent(series, ignored -> new ArrayList<>()).add(row);
    }
    System.out.println("format,encoder,setting,n,median_gate,median_psnr8,median_ssim,median_one_s,median_all_s");
    for (var curve : curves.entrySet()) {
      var rows = curve.getValue();
      System.out.println(curve.getKey() + "," + rows.size() + "," + median(rows, "gate") + ","
          + median(rows, "psnr8") + "," + median(rows, "ssim") + "," + median(rows, "one_seconds")
          + "," + median(rows, "all_seconds"));
    }
    for (String format : List.of("BC1", "BC2", "BC3", "BC4", "BC4_S", "BC5", "BC5_S")) {
      var best = curves.get(format + ",java,BEST");
      boolean scalar = format.startsWith("BC4") || format.startsWith("BC5");
      String nativeLevel = scalar && !format.endsWith("_S") ? scalarLevel(curves, format) : "L18";
      int expected = switch (format) {
        case "BC1", "BC4", "BC4_S" -> 10;
        case "BC5", "BC5_S" -> 6;
        default -> 4;
      };
      if (best == null || best.size() != expected) throw new IllegalStateException("missing BEST rows for " + format);
      var gaps = new ArrayList<Double>();
      var ratios = new ArrayList<Double>();
      for (Row java : best) {
        String image = java.get("image");
        Row amd = data.get(new Key(format, image, "amd", format.equals("BC1") ? "s0r2" : "s0"));
        Row nativeRow = data.get(new Key(format, image, "rgbcx", nativeLevel));
        if (format.equals("BC2") || format.endsWith("_S")) continue;
        if (nativeRow == null || amd == null) throw new IllegalStateException("missing reference for " + java.key());
        double ratio = java.number("one_seconds") / nativeRow.number("one_seconds");
        if (!Double.isFinite(ratio) || ratio <= 0) throw new IllegalStateException("invalid time: " + java.key());
        ratios.add(ratio);
        System.out.println("G4," + format + "," + image + "," + nativeLevel + "," + ratio);
        if (scalar) {
          if (java.error() > Math.min(amd.error(), nativeRow.error())) throw new IllegalStateException("G2 failed " + java.key());
        } else if (java.get("metric").equals("RGB_opaque")) {
          if (!format.equals("BC1")) throw new IllegalStateException("unexpected masked gate " + java.key());
        } else {
          double reference = Math.max(amd.number("gate"), nativeRow.number("gate"));
          double ours = java.number("gate");
          double gap = reference == ours ? 0 : reference - ours;
          if (Double.isNaN(gap)) throw new IllegalStateException("invalid quality score for " + java.key());
          gaps.add(gap);
        }
      }
      if (!ratios.isEmpty()) System.out.println("G4-summary," + format + "," + nativeLevel + "," + median(ratios)
          + "," + ratios.stream().mapToDouble(d -> d).max().orElseThrow()
          + "," + ratios.stream().filter(v -> v > 10).count() + "/" + ratios.size());
      if (format.equals("BC1") || format.equals("BC3")) {
        int gatedImages = format.equals("BC1") ? 8 : 4;
        if (gaps.size() != gatedImages) throw new IllegalStateException("missing gate inputs for " + format);
        double mean = gaps.stream().mapToDouble(d -> d).average().orElseThrow();
        double max = gaps.stream().mapToDouble(d -> d).max().orElseThrow();
        System.out.println("colour-gate," + format + "," + median(gaps) + "," + mean + "," + max);
        if (mean > .1 || max > .3) throw new IllegalStateException("quality gate failed for " + format);
      }
    }
  }

  private static String scalarLevel(Map<String, List<Row>> curves, String format) {
    String best = null;
    long lowest = Long.MAX_VALUE;
    double fastest = Double.POSITIVE_INFINITY;
    for (String setting : List.of("hl", "hr5", "hr10", "hr20", "hr40")) {
      var rows = curves.get(format + ",rgbcx," + setting);
      long total = rows.stream().mapToLong(Row::error).sum();
      double time = median(rows.stream().map(r -> r.number("one_seconds")).toList());
      if (total < lowest || total == lowest && time < fastest) {
        best = setting;
        lowest = total;
        fastest = time;
      }
    }
    return best;
  }

  private static String median(List<Row> rows, String field) {
    if (rows.stream().anyMatch(r -> r.get(field).isEmpty())) return "";
    return Double.toString(median(rows.stream().map(r -> r.number(field)).toList()));
  }

  private static double median(List<Double> data) {
    var values = data.stream().sorted().toList();
    int n = values.size();
    double lo = values.get((n - 1) / 2), hi = values.get(n / 2);
    return lo == hi ? lo : (lo + hi) / 2;
  }
}
