package net.sf.zekr.common.util;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import net.sf.zekr.engine.xml.XmlReadException;
import net.sf.zekr.engine.xml.XmlReader;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PackSecurityTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void installsOnlyAfterValidation() throws Exception {
        Path dest = tmp.newFolder().toPath();
        Path installed = dest.resolve("theme.properties");
        Files.writeString(installed, "previous");
        Path zip = pack("theme.properties");

        assertThrows(IOException.class, () -> ZipUtils.install(zip.toFile(), dest.toString(), null, staged -> {
            assertEquals("new", Files.readString(staged.resolve("theme.properties")));
            throw new IOException("Invalid theme descriptor");
        }));
        assertEquals("previous", Files.readString(installed));

        assertTrue(ZipUtils.install(zip.toFile(), dest.toString(), null, staged -> {
            assertEquals("new", Files.readString(staged.resolve("theme.properties")));
        }));
        assertEquals("new", Files.readString(installed));
    }

    @Test
    public void rejectsPlatformReservedNames() throws Exception {
        Path dest = tmp.newFolder().toPath();
        Path zip = pack("AUX.properties");
        assertThrows(IOException.class, () -> ZipUtils.install(zip.toFile(), dest.toString(), null,
                staged -> fail("Invalid packs must not be validated or published")));
        try (var entries = Files.list(dest)) {
            assertEquals(0, entries.count());
        }
    }

    @Test
    public void acceptsOrdinaryXmlAndRejectsDoctypeDeclarations() throws Exception {
        assertEquals("pack", new XmlReader(utf8("<pack/>")).getDocumentElement().getTagName());
        assertThrows(XmlReadException.class, () -> new XmlReader(utf8("<!DOCTYPE pack><pack/>")));
    }

    @Test
    public void retainsSupportedTranslationMarkupAndEscapesText() {
        String html = new VelocityUtils().processAya("A < B & C [[note]]");
        assertTrue(html.contains("A &lt; B &amp; C"));
        assertTrue(html.contains("class=\"commentText\""));
        assertTrue(html.contains(">note</span>"));
    }

    private Path pack(String entry) throws IOException {
        Path path = tmp.newFile().toPath();
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.putNextEntry(new ZipEntry(entry));
            zip.write("new".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return path;
    }

    private static ByteArrayInputStream utf8(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
