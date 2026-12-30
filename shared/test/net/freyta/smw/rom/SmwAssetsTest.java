package net.freyta.smw.rom;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** The ROM importer, with a synthetic ROM (no game data in the repository). */
public class SmwAssetsTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private final SyntheticRom s = new SyntheticRom();

    private String refusal(File f, long crc) {
        try {
            SmwAssets.build(f, s.patch, crc, p -> {});
            fail("accepted");
            return null;
        } catch (SmwAssets.Refused e) {
            return e.key;
        }
    }

    private File file(byte[]... parts) throws Exception { return SyntheticRom.write(tmp.newFile(), parts); }

    @Test public void expandsBothGraphicsBlocks() {
        assertArrayEquals(s.source(), SmwRomExpander.expand(s.rom));
    }

    @Test public void buildsTheAssetsWithAndWithoutCopierHeader() throws Exception {
        assertArrayEquals(s.dat, SmwAssets.build(file(s.rom), s.patch, s.crc(), p -> {}));
        assertArrayEquals(s.dat, SmwAssets.build(file(new byte[512], s.rom), s.patch, s.crc(), p -> {}));
    }

    @Test public void saysWhyAFileIsRefused() throws Exception {
        assertEquals("notRom", refusal(file(new byte[1234]), s.crc()));
        assertEquals("notRom", refusal(file(), s.crc()));
        byte[] other = s.rom.clone();
        other[0x7FC0] = 'Z';
        assertEquals("wrongGame", refusal(file(other), s.crc()));
        assertEquals("wrongGame", refusal(file(new byte[1 << 20]), s.crc()));
        byte[] modified = s.rom.clone();
        modified[0x100] ^= 1;
        assertEquals("headered", refusal(file(modified), s.crc()));
        // the real check: a file with the right title and size is not enough
        assertEquals("headered", refusal(file(s.rom), SmwRomExpander.ROM_CRC));
    }

    @Test public void installsAReadyMadeAssetsFileAndRejectsDamagedOnes() throws Exception {
        File dir = tmp.newFolder();
        assertFalse(SmwAssets.ready(dir));
        SmwAssets.install(file(s.dat), s.patch, dir, p -> {});
        assertTrue(SmwAssets.ready(dir));
        assertEquals(1, dir.list().length);
        assertFalse(SmwAssets.isAssetsFile(file(Arrays.copyOf(s.dat, s.dat.length - 40))));
        byte[] otherVersion = s.dat.clone();
        otherVersion[20] ^= 1;
        assertFalse(SmwAssets.isAssetsFile(file(otherVersion)));
    }

    @Test public void aFailedImportKeepsTheFolderClean() throws Exception {
        File dir = tmp.newFolder();
        try {
            SmwAssets.install(file(s.rom), s.patch, dir, p -> {});
            fail("accepted");
        } catch (SmwAssets.Refused e) {
            assertEquals("headered", e.key);
        }
        assertEquals(0, dir.list().length);
    }

    @Test public void shippedPatchIsForTheUsaRom() throws Exception {
        byte[] bps = Files.readAllBytes(root("shared/assets/smw_assets.bps"));
        assertEquals('B', bps[0]);
        assertTrue(BpsPatch.targetCrc(bps) != 0);
        assertTrue(BpsPatch.sourceCrc(bps) != 0);
    }

    /** The header the importer checks is the one the game checks. */
    @Test public void headerMatchesTheGame() throws Exception {
        String h = new String(Files.readAllBytes(root("app/jni/SMW_SRC/src/assets/smw_assets.h")), "UTF-8");
        Matcher sig = Pattern.compile("kAssets_Sig\\s+(.*)").matcher(h);
        assertTrue(sig.find());
        StringBuilder want = new StringBuilder();
        for (int b : SmwAssets.ASSETS_SIG) want.append(want.length() == 0 ? "" : ", ").append(b);
        assertTrue(sig.group(1), sig.group(1).contains(want));
        Matcher n = Pattern.compile("kNumberOfAssets\\s*=\\s*(\\d+)").matcher(h);
        assertTrue(n.find());
        assertEquals(SmwAssets.ASSET_COUNT, Integer.parseInt(n.group(1)));
    }

    private static java.nio.file.Path root(String path) {
        File d = new File("").getAbsoluteFile();
        while (!new File(d, "settings.gradle").isFile()) d = d.getParentFile();
        return new File(d, path).toPath();
    }
}
