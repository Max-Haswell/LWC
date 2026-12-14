package com.griefcraft.integration.currency;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * The iConomy 6 adapter keeps LWC alive in front of a plugin that is disabled,
 * absent or not enabled yet.
 * <p/>
 * LWC is {@code load: startup}, so its {@code load()} runs BEFORE iConomy is
 * enabled: every call into {@code com.iCo6.*} hits static state that is still
 * null, and the old adapter did exactly that in its constructor - a server with
 * a central bank account configured (the whole point of the feature) died in
 * the constructor with an NPE and LWC was never enabled. The old adapter also
 * captured {@code serverBankAccount} once at construction, so
 * {@code /lwc admin reload} could not change it, and answered {@code true} to
 * {@code isActive()} forever, even for a plugin that had failed to load.
 * <p/>
 * It also compiled against the stale iConomy6 jar whose
 * {@code Holdings.getBalance()} returns a {@code java.lang.Double} and whose
 * {@code Constants.Nodes.Major} is an enum constant, while the iConomy actually
 * run on this server ships the compatibility wrapper where {@code getBalance()}
 * returns a primitive {@code double} and {@code Nodes.Major} is an {@code Entry}:
 * both call shapes fail with {@code NoSuchMethodError} /
 * {@code NoSuchFieldError} at runtime, which is why the balance and the currency
 * name are read through reflection.
 * <p/>
 * This is a source scan: the adapter has no unit-testable seam (it needs a live
 * Bukkit server and a real iConomy), and the defects are call ordering and call
 * shape.
 */
public class iConomy6CurrencySourceTest {

    @Test
    public void theConstructorDoesNotTouchIConomy() throws Exception {
        String body = method(code(), "public iConomy6Currency()");

        assertNotNull("constructor must exist - the scan found nothing to check", body);

        assertFalse("the constructor looks the accounts up, and dies at startup for a server "
                        + "with a bank account configured:\n" + body,
                body.contains("accounts.get("));

        assertFalse("the constructor reads the configuration, and the bank account is then "
                        + "frozen for the rest of the session:\n" + body,
                body.contains("getString("));

        assertFalse("the constructor assigns the bank account to a field:\n" + body,
                body.contains("serverAccount ="));
    }

    @Test
    public void isActiveReflectsThePluginBeingEnabled() throws Exception {
        String source = code();

        String body = method(source, "public boolean isActive()");

        assertNotNull("isActive() must exist - the scan found nothing to check", body);

        assertFalse("isActive() answers true unconditionally, so an iConomy that failed to load "
                        + "or is disabled looks ready and the first charge crashes with a null "
                        + "database:\n" + body,
                body.contains("return true;"));

        assertTrue("isActive() must ask the plugin manager: if the iConomy instance is disabled "
                        + "or absent, the adapter must say so:\n" + body,
                body.contains("iConomyUsable()") || body.contains("isEnabled()"));

        // no unconditional probe anywhere: the helper is what gates the money
        // methods, so a "return true" in it would hide the same problem
        String helper = method(code(), "private boolean iConomyUsable()");

        assertNotNull("iConomyUsable() must exist - the scan found nothing to check", helper);

        assertFalse("iConomyUsable() answers true unconditionally:\n" + helper,
                helper.contains("return true;"));

        assertTrue("iConomyUsable() must probe the plugin manager:\n" + helper,
                helper.contains("getPluginManager()") && helper.contains("isEnabled()"));
    }

    @Test
    public void theServerBankAccountIsReadPerCall() throws Exception {
        String source = code();

        assertFalse("the bank account is cached in a field again, so /lwc admin reload cannot "
                        + "change it:\n" + source,
                source.contains("private String serverAccount;"));

        String reader = method(source, "private String serverAccount()");

        assertNotNull("a private serverAccount() reader must exist - the scan found nothing to check", reader);

        assertTrue("serverAccount() must read the live configuration:\n" + reader,
                reader.contains("configuration.getString(\"iConomy.serverBankAccount\""));
    }

    @Test
    public void everyMoneyMethodGuardsAndCatches() throws Exception {
        String source = code();

        for (String name : new String[]{
                "public double getBalance(Player player)",
                "public boolean canAfford(Player player, double money)",
                "public boolean canCentralBankAfford(double money)",
                "public double addMoney(Player player, double money)",
                "public double removeMoney(Player player, double money)"}) {

            String body = method(source, name);

            assertNotNull(name + " must exist - the scan found nothing to check", body);

            assertTrue(name + " must check that iConomy is actually enabled before calling it:\n" + body,
                    body.contains("iConomyUsable()"));

            assertTrue(name + " must catch every failure rather than let one out of the event "
                    + "handler:\n" + body,
                    body.contains("catch (Throwable e)"));

            assertTrue(name + " must be wrapped in try/catch:\n" + body,
                    body.contains("try {"));
        }
    }

    @Test
    public void theMismatchedCallShapesAreNotMadeDirectly() throws Exception {
        String source = stripComments(read(source()));

        String balance = method(source, "private static double balanceOf(Holdings holdings)");

        assertNotNull("balanceOf() must exist - the scan found nothing to check", balance);

        assertFalse("balanceOf() calls getBalance() directly: the two shapes of the jar and of "
                        + "the wrapper disagree on the descriptor, so the direct call dies with "
                        + "NoSuchMethodError on the new jar:\n" + balance,
                balance.contains("holdings.getBalance()"));

        assertTrue("balanceOf() must read the balance through reflection:\n" + balance,
                balance.contains("getMethod(\"getBalance\")"));

        String nameList = method(source, "private static List<String> majorNameList()");

        assertNotNull("majorNameList() must exist - the scan found nothing to check", nameList);

        assertFalse("majorNameList() reads Constants.Nodes.Major directly: its type differs "
                        + "between the vendored jar and the new wrapper (NoSuchFieldError):\n" + nameList,
                nameList.contains("Constants.Nodes"));

        assertFalse("the adapter reads the money name from the direct field:\n" + source,
                source.contains("Constants.Nodes"));

        assertFalse("the adapter reads the balance from the direct call:\n" + source,
                source.contains("holdings.getBalance()"));
    }

    @Test
    public void getMoneyNameAndFormatStayAnswerableWhenIConomyIsDown() throws Exception {
        String source = code();

        // the history path prints the currency name and the charge without asking
        // isActive() first, so both must answer something rather than throw
        String name = method(code(), "public String getMoneyName()");
        String format = method(code(), "public String format(double money)");

        assertNotNull("getMoneyName() must exist - the scan found nothing to check", name);
        assertNotNull("format() must exist - the scan found nothing to check", format);

        assertTrue("getMoneyName() must not let a failure escape:\n" + name,
                name.contains("catch (Throwable e)"));

        assertTrue("format() must not let a failure escape:\n" + format,
                format.contains("catch (Throwable e)"));
    }

    /** Strips line comments and block comments so the scans match code, not prose. */
    private static String stripComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }

    private static String code() throws Exception {
        return stripComments(read(source()));
    }

    private static File source() {
        String separator = File.separator;

        for (String prefix : new String[]{"", ".." + separator, ".." + separator + ".." + separator}) {
            File file = new File(prefix + "core" + separator + "src" + separator + "main" + separator + "java"
                    + separator + "com" + separator + "griefcraft" + separator + "integration" + separator + "currency"
                    + separator + "iConomy6Currency.java");

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException("iConomy6Currency.java was not found from " + new File("").getAbsolutePath());
    }

    private static String read(File file) throws Exception {
        FileInputStream in = new FileInputStream(file);

        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            try {
                in.close();
            } catch (Exception e) {
            }
        }
    }

    private static String method(String source, String signature) {
        int open = source.indexOf(signature);

        if (open < 0) {
            return null;
        }

        open = source.indexOf('{', open);

        if (open < 0) {
            return null;
        }

        int depth = 0;

        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);

            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;

                if (depth == 0) {
                    return source.substring(open, i + 1);
                }
            }
        }

        return null;
    }
}
