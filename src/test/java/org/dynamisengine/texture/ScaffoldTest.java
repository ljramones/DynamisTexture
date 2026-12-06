package org.dynamisengine.texture;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ScaffoldTest {
  @Test void buildsJava25WithoutPreview() throws Exception {
    byte[] header = Files.readAllBytes(Path.of("target/classes/module-info.class"));
    var version = java.nio.ByteBuffer.wrap(header);
    assertEquals(0, version.getShort(4), "preview classfile minor version");
    assertEquals(69, version.getShort(6), "Java 25 classfile major version");
  }

  @Test void shipsMeshForgeLicenseAndProjectAttribution() throws Exception {
    byte[] license = Files.readAllBytes(Path.of("LICENSE"));
    assertEquals("6727ef7a9b1844ba225c76436938c66a049ae5ddb4cb2936455f471be657493b",
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(license)));
    assertEquals("""
        DynamisTexture
        Copyright 2026 Larry Mitchell

        This product includes software developed as part of the DynamisTexture project.
        """, Files.readString(Path.of("NOTICE")));
  }

  @Test void verifyWorkflowCoversPullRequestsAndMergeCommits() throws Exception {
    String workflow = Files.readString(Path.of(".github/workflows/verify.yml"));
    assertTrue(workflow.contains("on:\n  push:\n    branches: [main]\n  pull_request:\n"));
    assertTrue(workflow.contains("mvn -B -ntp clean verify"));
  }

  @Test void documentationIndexLinksResolve() throws Exception {
    Path index = Path.of("docs/README.md");
    var links = Pattern.compile("\\]\\(([^)]+)\\)").matcher(Files.readString(index));
    int count = 0;
    while (links.find()) {
      assertTrue(Files.isRegularFile(index.resolveSibling(links.group(1))), links.group(1));
      count++;
    }
    assertTrue(count >= 7);
  }
}
