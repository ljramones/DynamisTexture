import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Collects one quality row per image and setting with both wall times and verified block payloads. */
public final class MilestoneCurves {
  private static final List<String> FORMATS = List.of("BC1", "BC2", "BC3", "BC4", "BC4_S", "BC5", "BC5_S");
  private record Group(String format, String encoder, String setting) {
    String name() { return String.join("-", format, encoder, setting); }
    boolean javaEncoder() { return encoder.equals("java"); }
    boolean timed() { return !encoder.equals("amd"); }
  }

  public static void main(String[] args) throws Exception {
    if (args.length != 4 || !List.of("ready", "final").contains(args[0])) {
      throw new IllegalArgumentException("usage: ready|final CORPUS WORK OUTPUT.csv");
    }
    boolean finish = args[0].equals("final");
    Path corpus = Path.of(args[1]), root = Path.of(args[2]);
    var work = Files.createDirectories(root.resolve("curve-rows"));
    List<String> names = Files.readAllLines(TextureInputs.HASHES).stream().skip(1)
        .map(row -> row.split("\t")[0]).toList();
    var all = new ArrayList<String>();
    for (var group : groups()) {
      List<String> stems = names.stream().filter(name -> name.startsWith(group.format + "-")).toList();
      Path rows = work.resolve(group.name() + ".csv");
      if (!Files.exists(rows)) {
        if (!complete(root, stems, group)) {
          if (finish) throw new IOException("incomplete group " + group);
          continue;
        }
        collect(group, corpus, root, rows);
      }
      var lines = Files.readAllLines(rows);
      if (lines.size() != stems.size() + 1) throw new IOException("wrong image count: " + rows);
      if (all.isEmpty()) all.add(lines.getFirst());
      if (!all.getFirst().equals(lines.getFirst())) throw new IOException("incompatible CSV " + rows);
      all.addAll(lines.subList(1, lines.size()));
    }
    if (finish) {
      Files.write(Path.of(args[3]), all);
      System.out.println("Collected " + (all.size() - 1) + " rows");
    }
  }

  private static List<Group> groups() {
    var groups = new ArrayList<Group>();
    for (String format : FORMATS) {
      for (String quality : List.of("FAST", "BALANCED", "BEST")) groups.add(new Group(format, "java", quality));
      if (format.equals("BC1") || format.equals("BC3")) {
        for (int level = 0; level <= 18; level++) groups.add(new Group(format, "rgbcx", "L" + level));
      } else if (format.equals("BC4") || format.equals("BC5")) {
        for (String radius : List.of("hl", "hr5", "hr10", "hr20", "hr40")) groups.add(new Group(format, "rgbcx", radius));
      }
      for (int speed = 0; speed < 3; speed++) {
        String setting = "s" + speed;
        if (format.equals("BC1")) {
          for (int refine : List.of(1, 2)) groups.add(new Group(format, "amd", setting + "r" + refine));
        } else groups.add(new Group(format, "amd", setting));
      }
    }
    return groups;
  }

  private static boolean complete(Path root, List<String> stems, Group group) throws IOException {
    for (String stem : stems) {
      if (!complete(root, stem, group)) return false;
    }
    return true;
  }

  private static boolean complete(Path root, String stem, Group group) throws IOException {
    if (group.javaEncoder()) {
      Path dir = root.resolve("java");
      return Files.isRegularFile(dir.resolve(stem + "-" + group.setting + "-one.seconds"))
          && Files.isRegularFile(dir.resolve(stem + "-" + group.setting + "-all.seconds"));
    }
    Path dir = root.resolve("ref");
    String prefix = stem + "-" + group.encoder + "-" + group.setting + "-";
    if (!group.timed()) return Files.isRegularFile(dir.resolve(prefix + "quality.dds"));
    return Files.isRegularFile(dir.resolve(prefix + "one.wall-seconds"))
        && Files.isRegularFile(dir.resolve(prefix + "all.wall-seconds"))
        && !TextureTimingPairs.needsRepeats(dir, prefix);
  }

  private static void collect(Group group, Path corpus, Path root, Path rows) throws Exception {
    System.out.println("Scoring " + group.name());
    Path partial = Files.createTempFile(rows.getParent(), group.name(), ".tmp");
    TextureReport.main(new String[]{group.format, corpus.toString(), root.toString(), group.encoder,
        group.setting, group.timed() ? "one" : "quality", partial.toString()});
    var lines = Files.readAllLines(partial);
    var out = new ArrayList<String>();
    out.add(lines.getFirst().replace(",threads,", ",quality_observation,")
        .replace(",seconds,process_wall_s,encode_cpu_s,matched_one_overhead_s,",
            ",one_seconds,one_process_wall_s,one_cpu_s,one_overhead_s,")
        + ",all_seconds,all_process_wall_s,all_cpu_s,all_matched_overhead_s,native_pairs");
    for (String line : lines.subList(1, lines.size())) {
      String image = line.substring(0, line.indexOf(','));
      String stem = group.format + "-" + image;
      if (group.javaEncoder()) {
        String seconds = Files.readString(root.resolve("java/" + stem + "-" + group.setting + "-all.seconds"));
        out.add(line + "," + seconds + ",,,,");
      } else if (group.timed()) {
        String prefix = stem + "-" + group.encoder + "-" + group.setting + "-";
        Path dir = root.resolve("ref");
        if (Files.mismatch(dir.resolve(prefix + "one.dds"), dir.resolve(prefix + "all.dds")) != -1) {
          throw new IOException("reference bytes differ between worker counts: " + prefix);
        }
        NativeTime time = TextureTimingPairs.all(dir, prefix);
        String estimate = time.encodeSeconds() > 0 ? Double.toString(time.encodeSeconds()) : "";
        out.add(line + "," + estimate + "," + time.processSeconds() + "," + time.cpuSeconds()
            + "," + time.overheadSeconds() + "," + time.pairs());
      } else {
        out.add(line + ",,,,,");
      }
    }
    Files.write(partial, out);
    Files.move(partial, rows, StandardCopyOption.ATOMIC_MOVE);
  }
}
