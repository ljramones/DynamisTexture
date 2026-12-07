import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Prints the complete G7 table; rule 16 records a quality miss and continues. */
public class HdrQualityGate {
  private record Score(double psnr, double logError) {
    static Score read(Path path) throws Exception {
      String[] row = Files.readString(path).strip().split(",");
      return new Score(Double.parseDouble(row[4]), Double.parseDouble(row[5]));
    }
  }

  public static void main(String[] args) throws Exception {
    Path root = Path.of(args[0]);
    Path rows = root.resolve("java");
    double sumGap = 0, maxGap = Double.NEGATIVE_INFINITY, sumJava = 0, sumAmd = 0, maxRatio = 0;
    int unsigned = 0, signed = 0;
    System.out.println("image,sign,java_mpsnr,amd_mpsnr,gap_db,java_log_rmse,amd_log_rmse,log_ratio,clamped");
    for (String entry : Files.readAllLines(root.resolve("inputs.csv"))) {
      String[] input = entry.split(",");
      String name = input[0];
      var java = Score.read(rows.resolve(name + "-final-BEST-all.csv"));
      var amd = Score.read(rows.resolve(name + "-amd-1-all.csv"));
      double gap = amd.psnr - java.psnr;
      double ratio = java.logError / amd.logError;
      boolean uf = name.endsWith("-uf");
      if (uf) {
        unsigned++;
        sumGap += gap;
        sumJava += java.logError;
        sumAmd += amd.logError;
        maxGap = Math.max(gap, maxGap);
        maxRatio = Math.max(ratio, maxRatio);
      } else {
        signed++;
      }
      System.out.printf(Locale.ROOT, "%s,%s,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%s%n",
          name.substring(0, name.length()-3), uf ? "UF" : "SF", java.psnr, amd.psnr,
          gap, java.logError, amd.logError, ratio, input[2]);
    }
    if (unsigned != 6 || signed != 6) throw new IllegalArgumentException("expected six pairs");
    boolean pass = sumGap / 6 <= .1 && maxGap <= .3 && sumJava <= sumAmd && maxRatio <= 1.05;
    System.out.printf(Locale.ROOT, "G7=%s mean_gap=%.9f max_gap=%.9f mean_java_log=%.9f mean_amd_log=%.9f max_ratio=%.9f%n",
        pass ? "PASS" : "MISS", sumGap / 6, maxGap, sumJava / 6, sumAmd / 6, maxRatio);
  }
}
