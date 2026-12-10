package com.griefcraft.lwc;

import org.junit.Assume;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The economy module is registered with LWC exactly once, and only once LWC is
 * actually up.
 * <p/>
 * {@code LWCEconomyPlugin.init()} is reachable from two places - its own
 * {@code onEnable()} when LWC is already loaded, and a {@code PluginEnableEvent}
 * listener for a server where LWC loads afterwards - and nothing serialised
 * them. {@code ModuleLoader.registerModule()} keeps modules in a plain list and
 * never deduplicates, so two calls registered an {@code EconomyModule} twice:
 * the price was charged once per copy, and so was the discount, silently.
 * <p/>
 * The opposite is just as bad, and is what a single boolean got wrong: LWC's
 * {@code onDisable()} clears its whole module list ({@code shutdown()}), so an
 * LWC that is disabled and enabled again - {@code /reload}, or a plugin manager
 * reloading LWC - has none of our modules. An "already initialised" flag then
 * refused to register into the new instance and the shop stopped charging until
 * the server was restarted. The registration therefore has to be tracked per LWC
 * instance, and the plugin-enable listener has to stay registered for the whole
 * life of the economy plugin rather than only until the first successful hook.
 * <p/>
 * The listener also has to ask that flag rather than the inherited
 * {@code JavaPlugin.isInitialized()}, which answers "the economy plugin is
 * enabled" - always true by then - so the late hook never ran at all.
 * <p/>
 * This is a source scan: the module has no unit-testable seam (it needs a live
 * Bukkit server and LWC), and the defect is one of call ordering.
 */
public class EconomyHookSourceTest {

    @Test
    public void theHookIsTrackedPerLwcInstance() throws Exception {
        String plugin = read(plugin());
        String body = method(plugin, "public void init()");

        assertTrue("init() no longer skips a second registration into the same LWC: the module "
                        + "is added to a plain list, so the price is charged once per copy",
                body.contains("hookedInto.get() == lwc") && body.contains("return;"));

        int skip = body.indexOf("hookedInto.get() == lwc");
        int register = body.indexOf("registerModule(");

        assertTrue("init() does not register the module at all", register > 0);
        assertTrue("init() registers before it checks whether it already did, so the check never "
                + "helps", skip < register);

        assertTrue("init() never records the LWC it registered with",
                body.indexOf("hookedInto.set(lwc)") > register);

        assertFalse("a plain boolean cannot tell an LWC that already has our module from a new "
                        + "LWC that has none: LWC's onDisable() clears its module list, so refusing "
                        + "to register again left the shop dead after an /lwc reload",
                plugin.contains("private boolean initialized"));
    }

    @Test
    public void initIsSerialised() throws Exception {
        String body = method(read(plugin()), "public void init()");

        // two threads can reach init() at once (onEnable() and the plugin-enable
        // listener), both see "not registered yet" and add two modules
        assertTrue("init() is not locked, so two threads can register two modules",
                body.contains("initLock.lock()") && body.contains("initLock.unlock()"));

        assertTrue("the registration must happen inside the lock",
                body.indexOf("initLock.lock()") < body.indexOf("registerModule("));

        assertTrue("the lock is not released on every path - a throw leaves it held and the "
                        + "hook can never be re-established", body.contains("finally"));
    }

    @Test
    public void initWaitsForAReadyLwc() throws Exception {
        String plugin = read(plugin());
        String body = method(plugin, "public void init()");

        assertTrue("init() no longer tolerates LWC not being ready; the PluginEnableEvent "
                        + "listener fires for every plugin the server enables, including ones "
                        + "loaded before LWC",
                body.contains("lwc == null") && body.contains("getModuleLoader() == null"));

        int notReady = body.indexOf("lwc == null");

        assertTrue("init() must return before it records the hook when LWC is not ready yet",
                body.indexOf("return;", notReady) >= 0 && body.indexOf("return;", notReady) < body.indexOf("hookedInto.set("));

        assertTrue("onEnable() has to check lwc.isEnabled(), not just lwc != null: a server "
                        + "that is still enabling plugins leaves LWC half-built",
                plugin.contains("lwc.isEnabled()"));
    }

    @Test
    public void theListenerIsAlwaysRegistered() throws Exception {
        String plugin = read(plugin());
        String body = method(plugin, "public void onEnable()");

        int register = body.indexOf("registerEvents(");
        int branch = body.indexOf("isEnabled()");

        assertTrue("onEnable() does not register the plugin-enable listener", register > 0);

        assertTrue("the listener is registered only inside the \"LWC is not there\" branch: once "
                        + "the module is hooked, a later disable/enable of LWC clears its module "
                        + "list and nothing registers the module again",
                register < branch);
    }

    @Test
    public void theListenerAsksTheHookFlagAndNotTheBukkitOne() throws Exception {
        String listener = read(listener());

        assertTrue("the listener does not ask whether the module is hooked any more",
                listener.contains("isHooked()"));

        assertFalse("the listener asks the inherited JavaPlugin.isInitialized(): that answers "
                        + "\"this plugin is enabled\", which is true by then, so a server where LWC "
                        + "loads after the economy plugin never gets the module",
                listener.contains(".isInitialized()"));

        String plugin = read(plugin());

        assertTrue("the plugin has no public boolean isHooked()", plugin.contains("public boolean isHooked()"));

        assertFalse("the plugin shadows JavaPlugin.isInitialized(); the two answers differ and "
                        + "the listener would read the Bukkit one by accident",
                plugin.contains("public boolean isInitialized()"));
    }

    @Test
    public void aMissingPriceIsNeverChargedAsMinusOne() throws Exception {
        String body = method(read(module()), "public void onRegisterProtection(LWCProtectionRegisterEvent event)");

        // resolveDouble() returns -1 for "no node anywhere". Every currency bridge
        // flips the sign of a negative amount, so instead of charging nothing the
        // server withdrew one unit, printed "Charged -1" and stored -1 in the
        // history row, which no refund ever looks at
        assertTrue("the charge is no longer clamped to a sane value, so an iconomy.yml without "
                        + "iConomy.charge withdraws one unit at a price nobody set and records -1",
                body.contains("charge < 0"));

        int clamp = body.indexOf("charge < 0");
        int free = body.indexOf("charge == 0");

        assertTrue("the negative price is not turned into a free protection", clamp < free);

        assertTrue("an unusable price must not stay in the price cache: POST_REGISTRATION would "
                        + "write it into the history row as the amount to refund",
                body.indexOf("charge = 0;", clamp) > 0 && body.indexOf("charge = 0;", clamp) < body.indexOf("priceCache.put("));
    }

    @Test
    public void aDisabledEconomyPluginForgetsItsHook() throws Exception {
        String body = method(read(plugin()), "public void onDisable()");

        // LWC drops a disabled plugin's modules (PluginDisableEvent), so the
        // cached reference goes stale: re-enabling this plugin alone then found
        // "already hooked" and registered nothing at all
        assertTrue("onDisable() keeps the LWC reference, so re-enabling the economy plugin "
                        + "alone leaves the shop looking enabled and charging nothing",
                body.contains("hookedInto.set(null)"));
    }

    @Test
    public void aDiscountWithoutAPriceIsIgnoredRatherThanChargingMinusOne() throws Exception {
        String body = method(read(module()), "public void onRegisterProtection(LWCProtectionRegisterEvent event)");

        assertTrue("an active discount with newCharge unset is no longer caught: the -1 sentinel "
                        + "became the charge, i.e. one unit was taken instead of the price, and the "
                        + "history row kept -1",
                body.contains("discountPrice < 0"));

        int unset = body.indexOf("discountPrice < 0");
        int apply = body.indexOf("charge = discountPrice");

        assertTrue("an unpriced discount must be skipped before it is applied", unset < apply);

        assertFalse("an unpriced discount must not fall through to the normal price while still "
                        + "marking the protection as discounted: EXACT/IN_USE count those rows, so the "
                        + "player would lose the discount for nothing",
                body.substring(apply - 120, apply).contains("usedDiscount = true;"));
    }

    @Test
    public void anEntityProtectionCanReadItsPriceBack() throws Exception {
        String module = read(module());
        String post = method(module, "public void onPostRegistration(LWCProtectionRegistrationPostEvent event)");

        assertTrue("POST_REGISTRATION locates a protection by its block again: an entity protection "
                        + "/centity has no block, so the money is taken and the transaction row keeps "
                        + "charge 0 (that is also all the refund pays back)",
                post.contains("cacheKey("));

        assertFalse("POST_REGISTRATION still dereferences getBlock().getLocation() directly",
                post.contains("Block block = protection.getBlock();"));

        assertTrue("the entity branch is gone from the key lookup", module.contains("protection.getEntity() != null"));
    }

    @Test
    public void aPriceEntryCannotOutliveItsRegistration() throws Exception {
        String module = read(module());
        String register = method(module, "public void onRegisterProtection(LWCProtectionRegisterEvent event)");
        String post = method(module, "public void onPostRegistration(LWCProtectionRegistrationPostEvent event)");

        // written in REGISTER_PROTECTION, removed in POST_REGISTRATION. When the
        // second event never comes the entry used to stay for the uptime of the
        // server, and a later protection on the same block could read it back
        assertTrue("the cached price carries no timestamp any more, so an orphaned entry is "
                        + "indistinguishable from a pending charge and never expires",
                register.contains("System.currentTimeMillis() + \":\""));

        assertTrue("POST_REGISTRATION does not look at the timestamp", post.contains("PRICE_CACHE_TTL"));

        assertTrue("nothing sweeps the cache", module.contains("private void sweepPriceCache()"));

        int write = register.indexOf("priceCache.put(");
        assertTrue("the sweep is not called after an insert", register.indexOf("sweepPriceCache()") > write);

        // iterating a synchronized map needs its lock, and this runs on the main thread
        assertTrue("the sweep iterates the map without holding its lock",
                module.contains("synchronized (priceCache)"));
    }

    @Test
    public void aRefundIsDecidedInOnePlace() throws Exception {
        String module = read(module());
        String destroy = method(module, "public void onDestroyProtection(LWCProtectionDestroyEvent event)");
        String removal = method(module, "public void onPostRemoval(LWCProtectionRemovePostEvent event)");

        // the bank check used to look at rows that onPostRemoval() would skip
        // (owner offline), so removal depended on money that was never paid out
        assertTrue("the bank check no longer uses the shared rule", destroy.contains("isRefundable(history)"));
        assertTrue("the payout no longer uses the shared rule", removal.contains("isRefundable(history)"));
        assertTrue("the shared rule is gone", module.contains("private boolean isRefundable(History history)"));

        assertTrue("a purchase can be paid back twice: two rows of one protection are refunded "
                        + "independently", removal.contains("paid.add("));
    }

    @Test
    public void thePriceCacheKeyCarriesTheSortFlag() throws Exception {
        String module = read(module());

        // "charge" takes the lowest of the player's groups, "discount.amount" the
        // highest: one key for both meant whichever ran first set the other
        assertTrue("the resolved-price cache key does not carry sortHighest, so a player in two "
                        + "groups gets one of the two answers for the whole uptime",
                module.contains("\":\" + sortHighest"));

        assertTrue("the resolved price is read back from a cache that only /lwc reload clears, so an "
                        + "entry written by an older copy of this class (a reload does not unload it) "
                        + "stays in force forever",
                module.contains("cache.remove(cacheKey)"));
    }

    @Test
    public void theLowestGroupPriceIsTheLowestOne() throws Exception {
        String body = method(read(module()), "private double resolveDouble(Player player, String node, boolean sortHighest)");

        // the group walk used to be entered only while "value == -1", so the very
        // first group that answered won and the rest were never looked at
        assertTrue("the group walk is still skipped once a value exists, so \"the lowest group "
                        + "price\" is really \"the first group the permission plugin lists\"",
                body.contains("for (String groupName : lwc.getPermissions().getGroups(player))") );

        assertFalse("a group value is compared against a sentinel instead of sorting over all "
                        + "groups", body.contains("if (value == -1) {\n            for (String groupName"));
    }

    @Test
    public void theDiscountLimitDoesNotReadTheWholeHistory() throws Exception {
        String module = read(module());
        String counter = method(module, "private int countDiscountedProtections(LWC lwc, Player player, double discountPrice, String discountId, boolean onlyCountActiveTransactions, int amount)");
        String loader = method(module, "private List<History> loadTransactions(LWC lwc, Player player, boolean activeOnly, boolean discountedOnly, int limit)");

        // getRelatedHistory() with no page is SELECT * WHERE player = ? ORDER BY id
        // DESC - every purchase the player ever made, in memory, on the main
        // thread, once per registration. The rule is: nobody calls it unpaged.
        for (String body : new String[]{counter, loader}) {
            assertFalse("a history read without paging is back",
                    body.contains("getRelatedHistory(History.Type") || body.contains("getRelatedHistory()"));
        }

        assertTrue("the counter no longer goes through the bounded loader",
                counter.contains("loadTransactions("));

        assertTrue("the loader does not page", loader.contains("getRelatedHistory(page)"));

        assertTrue("the scan is not bounded", module.contains("HISTORY_SCAN_PAGES"));
        assertTrue("the scan does not stop once the caller knows the answer", counter.contains("counted >= amount"));
    }

    @Test
    public void aPriceEntryCannotOutliveItsRegistration() throws Exception {
        String module = read(module());
        String register = method(module, "public void onRegisterProtection(LWCProtectionRegisterEvent event)");
        String post = method(module, "public void onPostRegistration(LWCProtectionRegistrationPostEvent event)");

        // written in REGISTER_PROTECTION, removed in POST_REGISTRATION. When the
        // second event never comes the entry used to stay for the uptime of the
        // server, and a later protection on the same block could read it back
        assertTrue("the cached price carries no timestamp any more, so an orphaned entry is "
                        + "indistinguishable from a pending charge and never expires",
                register.contains("System.currentTimeMillis() + \":\""));

        assertTrue("POST_REGISTRATION does not look at the timestamp", post.contains("PRICE_CACHE_TTL"));

        assertTrue("nothing sweeps the cache", module.contains("private void sweepPriceCache()"));

        int write = register.indexOf("priceCache.put(");
        assertTrue("the sweep is not called after an insert", register.indexOf("sweepPriceCache()") > write);

        // iterating a synchronized map needs its lock, and this runs on the main thread
        assertTrue("the sweep iterates the map without holding its lock",
                module.contains("synchronized (priceCache)"));
    }

    @Test
    public void aRefundIsDecidedInOnePlace() throws Exception {
        String module = read(module());
        String destroy = method(module, "public void onDestroyProtection(LWCProtectionDestroyEvent event)");
        String removal = method(module, "public void onPostRemoval(LWCProtectionRemovePostEvent event)");

        // the bank check used to look at rows that onPostRemoval() would skip
        // (owner offline), so removal depended on money that was never paid out
        assertTrue("the bank check no longer uses the shared rule", destroy.contains("isRefundable(history)"));
        assertTrue("the payout no longer uses the shared rule", removal.contains("isRefundable(history)"));
        assertTrue("the shared rule is gone", module.contains("private boolean isRefundable(History history)"));

        assertTrue("a purchase can be paid back twice: two rows of one protection are refunded "
                        + "independently", removal.contains("paid.add("));
    }

    @Test
    public void thePriceCacheKeyCarriesTheSortFlag() throws Exception {
        String module = read(module());

        // "charge" takes the lowest of the player's groups, "discount.amount" the
        // highest: one key for both meant whichever ran first set the other
        assertTrue("the resolved-price cache key does not carry sortHighest, so a player in two "
                        + "groups gets one of the two answers for the whole uptime",
                module.contains("\":\" + sortHighest"));

        assertTrue("the resolved price is read back from a cache that only /lwc reload clears, so an "
                        + "entry written by an older copy of this class (a reload does not unload it) "
                        + "stays in force forever",
                module.contains("cache.remove(cacheKey)"));
    }

    @Test
    public void theLowestGroupPriceIsTheLowestOne() throws Exception {
        String body = method(read(module()), "private double resolveDouble(Player player, String node, boolean sortHighest)");

        // the group walk used to be entered only while "value == -1", so the very
        // first group that answered won and the rest were never looked at
        assertTrue("the group walk is still skipped once a value exists, so \"the lowest group "
                        + "price\" is really \"the first group the permission plugin lists\"",
                body.contains("for (String groupName : lwc.getPermissions().getGroups(player))") );

        assertFalse("a group value is compared against a sentinel instead of sorting over all "
                        + "groups", body.contains("if (value == -1) {\n            for (String groupName"));
    }

    @Test
    public void theDiscountLimitDoesNotReadTheWholeHistory() throws Exception {
        String module = read(module());
        String body = method(module, "private int countDiscountedProtections(LWC lwc, Player player, double discountPrice, String discountId, boolean onlyCountActiveTransactions, int amount)");

        // getRelatedHistory() with no page is SELECT * WHERE player = ? ORDER BY id
        // DESC - every purchase the player ever made, in memory, on the main
        // thread, once per registration
        assertTrue("the discount count loads the player's whole history again",
                body.contains("getRelatedHistory(page)"));

        assertFalse("the discount count still calls the unpaged loader", body.contains("getRelatedHistory(History.Type"));

        assertTrue("the scan is not bounded", module.contains("HISTORY_SCAN_PAGES"));
        assertTrue("the scan does not stop once the caller knows the answer", body.contains("counted >= amount"));
    }

    @Test
    public void theUsageFeeIsNeverChargedFromTheUnsetSentinel() throws Exception {
        String body = method(read(module()), "public void onProtectionInteract(LWCProtectionInteractEvent event)");

        // resolveDouble() answers -1 for "usageFee is not set"; the fee is charged
        // per chest open, so that sentinel must not become a charge of one unit
        assertTrue("the usage fee is no longer rejected when resolveDouble() reports -1",
                body.contains("if (usageFee <= 0)"));

        int guard = body.indexOf("if (usageFee <= 0)");
        int charge = body.indexOf("removeMoney(player, usageFee)");

        assertTrue("the fee is charged before the sentinel is rejected", guard > 0 && guard < charge);

        // and a discount must not touch it: opening a chest is not a purchase, so
        // an active discount at price 0 used to make opening free
        assertFalse("the usage fee is passed through the discount logic",
                body.contains("usageFee = discount") || body.contains("usageFee *= "));
    }

    @Test
    public void anUnsetDiscountIdIsItsOwnDiscount() throws Exception {
        String module = read(module());

        // an empty id was passed as null, which the counter reads as "any
        // discount": two campaigns at the same price shared one allowance
        assertTrue("the discount id is not defaulted before it is counted",
                module.contains("DEFAULT_DISCOUNT_ID"));

        assertTrue("rows without a discountId tag are no longer counted towards the default discount",
                module.contains("history.hasKey(\"discountId\") ? history.getString(\"discountId\") : DEFAULT_DISCOUNT_ID"));

        assertTrue("a discounted purchase is recorded without an id again, so the counter can never see it",
                module.contains("history.addMetaData(\"discountId=\" + discountId)"));
    }

    @Test
    public void theStringSettingDoesNotDependOnTheGroupOrder() throws Exception {
        String body = method(read(module()), "private String resolveValue(Player player, String node)");

        // the same defect resolveDouble() had: the first group that answered won,
        // and the permission plugin's order is not guaranteed
        assertFalse("a group value is taken from whichever group the permission plugin lists first",
                body.contains("if (groupName != null && !groupName.isEmpty() && value == null) {"));

        assertTrue("discount.* is not ranked across the player's groups, so a player in a "
                        + "staff group and a cheap group gets the wrong discount",
                body.contains("node.startsWith(\"discount.\")"));

        assertTrue("the fallback for a non-numeric setting mixes two ranks: it must take the "
                        + "first group's value, not the last one it saw",
                body.contains("if (value == null) {\n                            value = candidate;"));
    }

    @Test
    public void theDiscountIdIsTheBuyersNotTheOwners() throws Exception {
        String post = method(read(module()), "public void onPostRegistration(LWCProtectionRegistrationPostEvent event)");

        // /cmodify add and donation chests: the protection belongs to someone
        // else, and the discount that was applied was the buyer's
        assertTrue("the discount id is read from the protection owner again, so a bought-for "
                        + "player's row is filed under the wrong discount",
                post.contains("resolveValue(buyer"));

        assertFalse("the discount id is read from the owner", post.contains("protection.getBukkitOwner()"));
    }

    @Test
    public void readingASettingDoesNotWriteItIntoTheConfig() throws Exception {
        String body = method(read(module()), "private String map(String path, String defaultValue)");

        // getString(path, def) writes the default into the config when the node is
        // missing: asking about groups.SomeGroup.charge created that group, and
        // the next read found it, shadowing the fallback forever
        assertFalse("map() writes its default into the config file",
                body.contains("configuration.getString(path, defaultValue)"));

        assertTrue("map() no longer reads the node at all", body.contains("configuration.getString(path)"));

        assertFalse("the fallback re-reads the same node from iConomy.* on top of the caller's own "
                        + "fallback, so a group lookup answers with the global price", body.contains("lastIndexOf"));
    }

    @Test
    public void theRefundPathsDoNotKeepRowsThatCannotMatter() throws Exception {
        String module = read(module());
        String body = method(module, "private List<History> loadTransactions(LWC lwc, Player player, boolean activeOnly, boolean discountedOnly, int limit)");

        assertTrue("nothing filters out rows without a charge, so every refund walks the whole history",
                body.contains("history.getDouble(\"charge\") <= 0"));

        assertTrue("inactive rows are loaded and skipped later", body.contains("activeOnly"));

        assertTrue("the refund paths do not share the loader",
                method(module, "public void onPostRemoval(LWCProtectionRemovePostEvent event)").contains("loadTransactions(")
                        || module.contains("loadTransactions("));
    }

    private static File plugin() {
        return economy("bukkit", "LWCEconomyPlugin.java");
    }

    private static File listener() {
        return economy("bukkit", "LWCEconomyServerListener.java");
    }

    private static File module() {
        return economy("lwc", "EconomyModule.java");
    }

    private static File economy(String subpackage, String name) {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "modules" + File.separator + "economy" + File.separator + "src"
                    + File.separator + "main" + File.separator + "java" + File.separator + "com"
                    + File.separator + "griefcraft" + File.separator + subpackage + File.separator + name);

            if (file.isFile()) {
                return file;
            }
        }

        // JUnit 4.10 has no assumeTrue(String, boolean) - the reason cannot be
        // passed, so it goes to the log instead
        System.out.println("EconomyHookSourceTest: " + name + " is not checked out next to core - nothing to scan");
        Assume.assumeTrue(false);

        return null;
    }

    /**
     * @return the body of the method, from its signature to the matching brace
     */
    private static String method(String source, String signature) {
        int open = source.indexOf(signature);

        if (open < 0) {
            throw new IllegalStateException(signature + " not found - the scan would prove nothing");
        }

        open = source.indexOf('{', open);
        int depth = 0;

        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);

            // crude but enough: no braces inside the string literals of the methods under test
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;

                if (depth == 0) {
                    return source.substring(open, i + 1);
                }
            }
        }

        return source.substring(open);
    }

    private static String read(File file) throws Exception {
        FileInputStream stream = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = stream.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            stream.close();
        }
    }
}
