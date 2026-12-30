package net.freyta.smw.rom;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/**
 * Computer side of build-with-rom.sh: same importer as the apps, run with the JDK.
 * Usage: BuildAssets &lt;rom or smw_assets.dat&gt; &lt;smw_assets.bps&gt; &lt;output folder&gt; [expected ROM CRC32, tests only]
 */
public final class BuildAssets {
    private BuildAssets() {}

    public static void main(String[] a) throws Exception {
        if (a.length < 3 || a.length > 4) {
            System.err.println("usage: BuildAssets <rom> <smw_assets.bps> <output folder> [rom crc32]");
            System.exit(2);
        }
        File rom = new File(a[0]);
        File dir = new File(a[2]);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            System.err.println("cannot create " + dir);
            System.exit(2);
        }
        try {
            byte[] patch;
            try (InputStream in = new FileInputStream(a[1])) { patch = SmwAssets.readAll(in); }
            File out;
            if (a.length == 4 && !SmwAssets.isAssetsFile(rom)) {
                out = new File(dir, SmwAssets.ASSETS_FILE);
                byte[] dat = SmwAssets.build(rom, patch, Long.parseLong(a[3], 16), p -> {});
                SmwAssets.copyAtomically(new java.io.ByteArrayInputStream(dat), out);
            } else {
                out = SmwAssets.install(rom, patch, dir, p -> {});
            }
            System.out.println(out + " (" + out.length() + " bytes)");
        } catch (SmwAssets.Refused e) {
            System.err.println(explain(e.key, rom));
            System.exit(1);
        }
    }

    private static String explain(String key, File rom) {
        switch (key) {
            case "notRom": return rom.getName() + " is not a SNES ROM. Extract it first if it is a .zip.";
            case "wrongGame": return rom.getName() + " is a ROM of another game. Super Mario World (USA) is needed.";
            case "headered": return rom.getName() + " is another version of Super Mario World, or a modified ROM. "
                    + "Use the original USA cartridge dump (512 KB, CRC32 b19ed489).";
            case "noSpace": return "no space left to write smw_assets.dat.";
            default: return "could not read " + rom + ".";
        }
    }
}
