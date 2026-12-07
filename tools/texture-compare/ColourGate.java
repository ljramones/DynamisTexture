import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/** G1/G3 combine the independently scored reports. Exit 2 is a mandatory stop, 1 misses a target. */
public final class ColourGate {
  public static void main(String[] args) throws Exception {
    Path reports = Path.of(args[0]);
    var output = new ArrayList<String>();
    output.add("format,image,metric,gated,java_best,rgbcx_L18,amd_highest,gap_db");
    int verdict = 0;
    for (String format : new String[]{"BC1", "BC3", "BC2"}) {
      var ours = rows(reports.resolve(format + "-java-BEST.csv"));
      var amd = rows(reports.resolve(format + "-amd.csv"));
      var rgbcx = format.equals("BC2") ? Map.<String, String[]>of() : rows(reports.resolve(format + "-rgbcx.csv"));
      if (!ours.keySet().equals(amd.keySet()) || (!format.equals("BC2") && !ours.keySet().equals(rgbcx.keySet()))) {
        throw new IllegalArgumentException("source list differs between encoders for " + format);
      }
      var gaps = new ArrayList<Double>();
      double sum = 0, worst = Double.NEGATIVE_INFINITY;
      for (var e : ours.entrySet()) {
        String image = e.getKey();
        double java = score(e.getValue(), format);
        boolean cutout = format.equals("BC1") && e.getValue()[5].equals("RGB_opaque");
        double reference = referenceScore(amd.get(image), format, cutout);
        String nativeScore = "";
        if (!rgbcx.isEmpty()) {
          double nativeValue = referenceScore(rgbcx.get(image), format, cutout);
          nativeScore = rgbcx.get(image)[6];
          reference = Math.max(reference, nativeValue);
        }
        boolean gated = !format.equals("BC2") && !cutout;
        double gap = java == reference ? 0 : reference - java;
        if (gated) {
          gaps.add(gap);
          sum += gap;
          worst = Math.max(worst, gap);
        }
        output.add(String.join(",", format, image, e.getValue()[5], Boolean.toString(gated),
            Double.toString(java), nativeScore, amd.get(image)[6],
            reference == Double.NEGATIVE_INFINITY ? "" : Double.toString(gap)));
      }
      int n = gaps.size();
      if (n > 0) {
        if (n != (format.equals("BC1") ? 8 : 4)) {
          throw new IllegalArgumentException("incomplete gate " + format);
        }
        double mean = sum / n;
        gaps.sort(Double::compare);
        double median = (gaps.get((n - 1) / 2) + gaps.get(n / 2)) / 2;
        System.out.println(format + " median gap " + median + " dB, mean " + mean + " dB, maximum " + worst + " dB");
        int status = mean > .3 || worst > .6 ? 2 : mean > .1 || worst > .3 ? 1 : 0;
        verdict = Math.max(verdict, status);
      }
    }
    Files.write(reports.resolve("colour-gates.csv"), output);
    if (verdict != 0) {
      System.exit(verdict);
    }
  }

  private static double referenceScore(String[] row, String format, boolean cutout) {
    if (cutout && row[5].equals("ignores alpha") && row[6].isEmpty()) {
      return Double.NEGATIVE_INFINITY;
    }
    return score(row, format);
  }

  private static double score(String[] row, String format) {
    boolean cutout = row[0].equals("fern") || row[0].equals("grass");
    String metric = format.equals("BC1") ? (cutout ? "RGB_opaque" : "RGB") : "RGBA";
    if (!row[5].equals(metric)) {
      throw new IllegalArgumentException("incorrect metric for " + format);
    }
    double score = Double.parseDouble(row[6]);
    if (Double.isNaN(score)) {
      throw new IllegalArgumentException("invalid PSNR for " + row[0]);
    }
    return score;
  }

  private static Map<String, String[]> rows(Path csv) throws Exception {
    var rows = new LinkedHashMap<String, String[]>();
    for (var line : Files.readAllLines(csv).stream().skip(1).toList()) {
      String[] fields = line.split(",", -1);
      if (rows.put(fields[0], fields) != null) {
        throw new IllegalArgumentException("duplicate row in " + csv);
      }
    }
    return rows;
  }
}
