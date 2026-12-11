/*
 * Copyright 2011 Tyler Blair. All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without modification, are
 * permitted provided that the following conditions are met:
 *
 *    1. Redistributions of source code must retain the above copyright notice, this list of
 *       conditions and the following disclaimer.
 *
 *    2. Redistributions in binary form must reproduce the above copyright notice, this list
 *       of conditions and the following disclaimer in the documentation and/or other materials
 *       provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE AUTHOR ''AS IS'' AND ANY EXPRESS OR IMPLIED
 * WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND
 * FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE AUTHOR OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
 * ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF
 * ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 * The views and conclusions contained in the software and documentation are those of the
 * authors and contributors and should not be interpreted as representing official policies,
 * either expressed or implied, of anybody else.
 */

package com.griefcraft.lwc;

import com.griefcraft.bukkit.LWCEconomyPlugin;
import com.griefcraft.integration.ICurrency;
import com.griefcraft.model.History;
import com.griefcraft.model.LWCPlayer;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCProtectionDestroyEvent;
import com.griefcraft.scripting.event.LWCProtectionInteractEvent;
import com.griefcraft.scripting.event.LWCProtectionRegisterEvent;
import com.griefcraft.scripting.event.LWCProtectionRegistrationPostEvent;
import com.griefcraft.scripting.event.LWCProtectionRemovePostEvent;
import com.griefcraft.scripting.event.LWCReloadEvent;
import com.griefcraft.util.Colors;
import com.griefcraft.util.StringUtil;
import com.griefcraft.util.config.Configuration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.inventory.InventoryHolder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

public class EconomyModule extends JavaModule {

    public enum DiscountType {

        /**
         * The discount will apply while the player has under X protections total.
         */
        TOTAL,

        /**
         * The discount will only give the player X discounted protections - no more.
         */
        EXACT,

        /**
         * The discount will apply while the player has under X DISCOUNTED protections total.
         * This is different from TOTAL because if they have 5 free protections, they get 5
         * for free, and if they remove one of the free ones, they will get 1 protection
         * for free.
         */
        IN_USE

    }

    private Logger logger = Logger.getLogger("LWC");

    /**
     * The iConomy module configuration
     */
    private Configuration configuration = Configuration.load("iconomy.yml");

    /**
     * The bukkit plugin
     */
    private LWCEconomyPlugin plugin;

    /**
     * The discount type to use
     */
    private DiscountType discountType;

    /**
     * How long a charge may wait for its POST_REGISTRATION, in milliseconds.
     * <p/>
     * Normally this is a handful of ticks. It is longer when the registration
     * itself is asynchronous (there is a warning for exactly that, "underlying
     * database is async"), and an entry has to survive that. Anything older is
     * a leak, not a pending charge.
     */
    private static final long PRICE_CACHE_TTL = 5 * 60 * 1000L;

    /**
     * After this many inserts the stale entries are swept.
     */
    private static final int PRICE_CACHE_SWEEP_THRESHOLD = 256;

    /**
     * How much of a player's history the discount limit looks at, in pages of
     * {@link #HISTORY_SCAN_PAGE_SIZE}. 10 pages is 2 000 purchases worth of
     * histories - far more than any discount limit, and small enough to stay off
     * the tick budget.
     */
    private static final int HISTORY_SCAN_PAGES = 10;

    private static final int HISTORY_SCAN_PAGE_SIZE = com.griefcraft.modules.history.HistoryModule.ITEMS_PER_PAGE;

    /**
     * What an unset {@code discount.id} means. Rows written before this existed
     * carry no id at all, so they keep counting towards the default discount -
     * see {@link #countDiscountedProtections}.
     */
    private static final String DEFAULT_DISCOUNT_ID = "default";

    /**
     * A cache of prices. When a value is inputted, it stays in memory for milliseconds at best.
     * The best way to do this? ha, probably not
     * <p/>
     * The value is {@code "<millis>:<price>"} (plus the {@code d} discount
     * marker, i.e. {@code "<millis>:d<float>"}) so an entry can go stale.
     */
    private Map<Location, String> priceCache = Collections.synchronizedMap(new HashMap<Location, String>());

    /**
     * Inserts since the last sweep of {@link #priceCache}.
     */
    private final AtomicInteger priceCacheInserts = new AtomicInteger();

    /**
     * Our cache
     */
    // written from onReload (main thread) and read from price lookups that can
    // run on another thread; a plain HashMap read while reload clears it answers
    // null or loops. Mirrors priceCache above.
    private final Map<String, String> cache = Collections.synchronizedMap(new HashMap<String, String>());

    public EconomyModule(LWCEconomyPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onReload(LWCReloadEvent event) {
        // Both caches key off values read from iconomy.yml and from the group
        // list, and both were filled once and kept forever: /lwc admin reload
        // did not change a single price until the server was restarted, and
        // every player who ever got a price stayed in memory for the uptime.
        cache.clear();
        priceCache.clear();

        // the warnings are keyed per node: after the owner fixes iconomy.yml and
        // reloads, the same mistake has to be reported again
        warned.clear();
    }

    /**
     * Drop the entries whose registration never finished.
     * <p/>
     * An entry is written in REGISTER_PROTECTION and removed in POST_REGISTRATION.
     * When the second event does not come - the registration threw, another
     * plugin cancelled and retried it elsewhere, the row could not be written -
     * the entry stayed forever: a free chest was caught, a non-free one was not,
     * and a later protection on the same coordinates could pick up the old
     * price. Every place that removes an entry covers one known path; this
     * covers the ones nobody thought of.
     */
    private void sweepPriceCache() {
        if (priceCacheInserts.incrementAndGet() % PRICE_CACHE_SWEEP_THRESHOLD != 0) {
            return;
        }

        long now = System.currentTimeMillis();
        List<Location> stale = new ArrayList<Location>();

        // the map is a synchronized wrapper: iterating it needs the lock, and one
        // of the threads that reach this is the main server thread
        synchronized (priceCache) {
            for (Map.Entry<Location, String> entry : priceCache.entrySet()) {
                String value = entry.getValue();
                int separator = value == null ? -1 : value.indexOf(':');

                if (separator <= 0) {
                    stale.add(entry.getKey());
                    continue;
                }

                try {
                    if (now - Long.parseLong(value.substring(0, separator)) > PRICE_CACHE_TTL) {
                        stale.add(entry.getKey());
                    }
                } catch (NumberFormatException e) {
                    stale.add(entry.getKey());
                }
            }

            for (Location location : stale) {
                priceCache.remove(location);
            }
        }
    }

    @Override
    public void onProtectionInteract(LWCProtectionInteractEvent event) {
        if (event.getResult() != Result.DEFAULT || !event.canAccess()) {
            return;
        }

        if (!configuration.getBoolean("iConomy.enabled", true)) {
            return;
        }

        LWC lwc = event.getLWC();
        Protection protection = event.getProtection();
        Player player = event.getPlayer();

        // first, do we still have a currency processor?
        if (!lwc.getCurrency().isActive()) {
            return;
        }

        // is it actually a container? :p
        // An entity protection (a chest in a minecart) has no block at all, and
        // getBlock() also answers null for a protection in an unloaded world;
        // that dereference threw out of the interaction handler.
        Block protectedBlock = protection.getBlock();

        if (protectedBlock == null || !(protectedBlock.getState() instanceof InventoryHolder)) {
            return;
        }

        // Are they right clicking the chest (aka open) ?
        if (event.getEvent().getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        // Usage fee
        //
        // resolveDouble() answers -1 for "set nowhere", and this fee is charged
        // per open, not per protection: the footer of iconomy.yml documents it as
        // 0.00, so a missing node means "free", not "one unit". It is also not a
        // price for the discount: opening a chest is not a purchase, so a player
        // with a discount must not open their own chest for free because
        // discount.newCharge happens to be 0.
        double usageFee = resolveDouble(player, "usageFee", false);

        // No fee! :D
        if (usageFee <= 0) {
            return;
        }

        // Can they afford it?
        if (!lwc.getCurrency().canAfford(player, usageFee)) {
            // Nope!
            player.sendMessage(Colors.Red + "You need " + lwc.getCurrency().format(usageFee) + " to open your protection!");
            event.setResult(Result.CANCEL);
            return;
        }

        // Charge them!
        lwc.getCurrency().removeMoney(player, usageFee);
        player.sendMessage(Colors.Green + "You have been charged " + lwc.getCurrency().format(usageFee) + " to open your protection.");
    }

    @Override
    public void onDestroyProtection(LWCProtectionDestroyEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!configuration.getBoolean("iConomy.enabled", true)) {
            return;
        }

        // is refunding enabled?
        if (!configuration.getBoolean("iConomy.refunds", true)) {
            return;
        }

        if (!LWC.getInstance().isHistoryEnabled()) {
            return;
        }

        LWC lwc = event.getLWC();
        Protection protection = event.getProtection();
        Player player = event.getPlayer();

        // first, do we still have a currency processor?
        if (!lwc.getCurrency().isActive()) {
            return;
        }

        // Does it support the server bank feature
        if (!lwc.getCurrency().usingCentralBank()) {
            return;
        }

        // load the transactions so we can check the server bank
        List<History> transactions = protection.getRelatedHistory(History.Type.TRANSACTION);

        // Only the rows onPostRemoval() will actually pay back. This loop used to
        // check every row and onPostRemoval() paid only the ones whose owner is
        // online, so a protection bought partly by a player who has since left
        // for good made the removal depend on money that would never be paid
        // out - "The Server's Bank does not contain enough funds" for a refund
        // that was never going to happen.
        for (History history : transactions) {
            if (!isRefundable(history)) {
                continue;
            }

            // check the server bank
            if (!lwc.getCurrency().canCentralBankAfford(history.getDouble("charge"))) {
                player.sendMessage(Colors.Red + "The Server's Bank does not contain enough funds to remove that protection!");
                event.setCancelled(true);
                return;
            }
        }
    }

    /**
     * Whether a transaction row is one this module pays back when the protection
     * is removed.
     * <p/>
     * It is one rule in one place because it is used three times - to check that
     * the server bank can cover the refund, to decide what to pay, and (before
     * 4.6.5) in a slightly different spelling in each, which is how a row that
     * was checked ended up not being paid and vice versa.
     *
     * @param history a history row of the protection
     * @return true if removing the protection pays this row back now
     */
    private boolean isRefundable(History history) {
        if (history.getStatus() == History.Status.INACTIVE) {
            return false;
        }

        // negative or 0: nothing was paid, nothing to give back (a free
        // protection is recorded with 0)
        if (history.getDouble("charge") <= 0) {
            return false;
        }

        // the money goes to an account, and an offline player has none to credit:
        // the refund is skipped and the row stays as it is
        return findPlayer(history.getPlayer()) != null;
    }

    /**
     * The key a price is cached under for a protection.
     * <p/>
     * A block protection caches by {@code Block.getLocation()} and the key it
     * reads back in POST_REGISTRATION is {@code Protection.getBlock().getLocation()}.
     * An <b>entity</b> protection (/centity) has no block: {@code getBlock()}
     * always answers null there, so the read-back could never find the entry it
     * had just written. The price was taken from the player and then thrown
     * away - and the transaction row stayed in the history with charge 0, which
     * is also what the refund pays back. The same coordinates the event stored
     * for the registration (the block the entity stands on) are used instead.
     *
     * @param protection the protection
     * @return the cache key, or null when the protection cannot be located
     */
    private static Location cacheKey(Protection protection) {
        if (protection == null) {
            return null;
        }

        Block block = protection.getBlock();

        if (block != null) {
            return block.getLocation();
        }

        if (protection.getEntity() != null) {
            World world = Bukkit.getWorld(protection.getWorld());

            if (world == null) {
                return null;
            }

            return new Location(world, protection.getX(), protection.getY(), protection.getZ());
        }

        return null;
    }

    @Override
    public void onPostRegistration(LWCProtectionRegistrationPostEvent event) {
        if (!configuration.getBoolean("iConomy.enabled", true)) {
            return;
        }

        if (!LWC.getInstance().isHistoryEnabled()) {
            return;
        }

        Protection protection = event.getProtection();

        // we need to inject the iconomy price into the transaction!
        // (an entity protection has no block - see cacheKey())
        Location location = cacheKey(protection);

        // Uh-oh! This REALLY should never happen ... !
        if (location == null || !priceCache.containsKey(location)) {
            return;
        }

        // okey, get how much they were charged
        String cachedPrice = priceCache.get(location);

        // the entry can be gone between containsKey() and get(): the map is
        // shared with the sweep, and a null here used to throw an NPE out of
        // the event
        if (cachedPrice == null) {
            return;
        }

        // "<millis>:<price>": an entry this old belongs to a registration that
        // never finished, and charging it now would put a price on a completely
        // different chest that happens to sit on the same block
        int separator = cachedPrice.indexOf(':');

        if (separator > 0) {
            // a malformed stamp is not a reason to lose the charge: the price
            // itself is still readable behind the separator, and the sweep will
            // take the entry out if it is really broken
            try {
                long stored = Long.parseLong(cachedPrice.substring(0, separator));

                if (System.currentTimeMillis() - stored > PRICE_CACHE_TTL) {
                    priceCache.remove(location);
                    return;
                }
            } catch (NumberFormatException e) {
                // keep going, the price is behind the separator either way
                separator = -1;
            }

            if (separator > 0) {
                cachedPrice = cachedPrice.substring(separator + 1);
            }
        } else {
            // written by an older copy of this class (nothing removes a plugin's
            // classes on /lwc reload), or by nobody: treat it as fresh
            logger.warning("LWC-iConomy: price cache entry \"" + cachedPrice + "\" has no timestamp, treating it as fresh");
        }

        boolean usedDiscount = cachedPrice.startsWith("d");
        double charge;

        try {
            charge = Double.parseDouble(usedDiscount ? cachedPrice.substring(1) : cachedPrice);
        } catch (NumberFormatException e) {
            // a price that is not a number cannot be recorded, and the discount
            // bookkeeping below must not run for it either
            logger.severe("LWC-iConomy: unreadable cached price \"" + cachedPrice + "\", the transaction is left uncharged");
            priceCache.remove(location);
            return;
        }

        // get related transactions..
        List<History> transactions = protection.getRelatedHistory(History.Type.TRANSACTION);

        // The row is written by registerProtection(), so it is normally there -
        // but "normally" is not a guarantee: history can be switched off between
        // the two events, a plugin can cancel the registration and re-add it, and
        // the loader can answer an empty list for a protection it just made.
        // This used to log and then call transactions.get(-1), i.e. throw
        // IndexOutOfBoundsException out of the post-registration event and skip
        // the priceCache.remove() below.
        if (transactions.isEmpty()) {
            logger.severe("LWC-iConomy POST_REGISTRATION encountered a severe problem!: transactions.size() == 0");
            priceCache.remove(location);
            return;
        }

        // get the last entry
        History history = transactions.get(transactions.size() - 1);

        // add the price
        history.addMetaData("charge=" + charge);

        // was it a discount?
        if (usedDiscount) {
            history.addMetaData("discount=true");

            // The id is written even when it is not configured: the counter asks
            // for DEFAULT_DISCOUNT_ID in that case, and a row without the tag was
            // skipped by it - the discount then never ran out.
            //
            // A body protection can have been bought by someone else (a /cmodify
            // add, a donation chest), so the discount that was applied is the one
            // of the player who paid - not of the owner, and not the server
            // default that resolveValue(null, ...) answers when nobody is online.
            Player buyer = findPlayer(history.getPlayer());
            String discountId = resolveValue(buyer, "discount.id");

            if (discountId.isEmpty()) {
                discountId = DEFAULT_DISCOUNT_ID;
            }

            history.addMetaData("discountId=" + discountId);
        }

        // save it immediately
        history.saveNow();

        // we no longer need the value in the price cache :)
        priceCache.remove(location);
    }

    @Override
    public void onPostRemoval(LWCProtectionRemovePostEvent event) {
        if (!configuration.getBoolean("iConomy.enabled", true)) {
            return;
        }

        // is refunding enabled?
        if (!configuration.getBoolean("iConomy.refunds", true)) {
            return;
        }

        if (!LWC.getInstance().isHistoryEnabled()) {
            return;
        }

        LWC lwc = event.getLWC();
        Protection protection = event.getProtection();

        // first, do we still have a currency processor?
        if (!lwc.getCurrency().isActive()) {
            return;
        }

        // we need to refund them, load up transactions
        List<History> transactions = protection.getRelatedHistory(History.Type.TRANSACTION);

        // the currency to use
        ICurrency currency = lwc.getCurrency();

        // a row can only be paid out once: two histories of the same protection
        // (a real one: a player added to the protection, or a double chest that
        // was registered twice) used to be paid independently, and removing the
        // protection paid the same purchase back twice
        Set<String> paid = new HashSet<String>();

        for (History history : transactions) {
            if (!isRefundable(history)) {
                continue;
            }

            double charge = history.getDouble("charge");

            // the identity of the purchase: its own id when it has one, and
            // otherwise its owner and the moment it was written. A row without
            // an id is one the loader has not round-tripped yet, and the same
            // loader is what created the duplicate.
            String identity = history.getId() > 0
                    ? "id:" + history.getId()
                    : history.getPlayer() + ":" + history.getTimestamp() + ":" + charge;

            if (!paid.add(identity)) {
                logger.warning("LWC-iConomy: transaction " + identity + " appears twice on one protection, refunding it once");
                continue;
            }

            Player owner = findPlayer(history.getPlayer());

            // isRefundable() already asked, but findPlayer() is the only way to
            // get the Player object back
            if (owner == null) {
                continue;
            }

            currency.addMoney(owner, charge);
            owner.sendMessage(Colors.Green + "You have been refunded " + currency.format(charge) + " because an LWC protection of yours was removed!");
        }
    }

    @Override
    public void onRegisterProtection(LWCProtectionRegisterEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!configuration.getBoolean("iConomy.enabled", true)) {
            return;
        }

        LWC lwc = event.getLWC();
        Block block = event.getBlock();
        Player player = event.getPlayer();

        // currency handler to use
        ICurrency currency = lwc.getCurrency();

        if (!currency.isActive()) {
            return;
        }

        // if a discount was used
        boolean usedDiscount = false;

        // how much to charge the player
        double charge = 0D;

        String value;
        // Check for a block override charge
        if ((value = lwc.resolveProtectionConfiguration(block, "charge")) != null) {
            try {
                charge = Double.parseDouble(value);
            } catch (NumberFormatException e) {
                // A block override is text from protections.yml, and one typo
                // ("5 dollars" instead of "5") used to be swallowed here: the
                // charge stayed 0D and the player got a free protection without
                // a word in the log, while every other nonsense price is
                // reported by warnOnce(). Zero is still the answer - there is
                // no number to charge - but say why.
                warnOnce("charge-override:" + value, "LWC-iConomy: the charge override \"" + value
                        + "\" for " + block.getType() + " is not a number, so that protection is free. Fix the charge in protections.yml.");
            }
        } else {
            charge = resolveDouble(player, "charge", false);
        }

        // check if they have a discount available
        try {
            boolean isDiscountActive = Boolean.parseBoolean(resolveValue(player, "discount.active"));

            if (isDiscountActive) {
                int discountedProtections = resolveInt(player, "discount.amount", true);
                double discountPrice = resolveDouble(player, "discount.newCharge", false);

                // A discount without a newCharge is not a discount. resolveDouble()
                // answers -1 for "set nowhere", and that used to be assigned to the
                // charge as-is, i.e. a player who had one got *one unit taken*
                // instead of the price they should pay, and the history row kept -1.
                // It cannot fall back to the normal price either: that would record
                // "discount used" (usedDiscount) for a protection that was bought at
                // full price, and EXACT/IN_USE count exactly those rows - the player
                // would lose their discount for nothing. So the discount is ignored.
                if (discountPrice < 0) {
                    logger.warning("LWC-iConomy: discount.active is true but discount.newCharge is not set. The discount is ignored, the normal price is charged; set discount.newCharge in iconomy.yml.");
                    discountPrice = -1;
                } else if (discountedProtections > 0) {
                    int currentProtections = 0;

                    // Match the discount type. The value comes from iconomy.yml
                    // and from a permission node, i.e. from text an owner can
                    // mistype - and it is empty whenever the discount section
                    // only sets "active"/"amount". valueOf() then threw
                    // IllegalArgumentException, which is NOT a
                    // NumberFormatException: it escaped the catch below, out of
                    // onRegisterProtection(), where ModuleLoader rethrows it as a
                    // ModuleException - the player saw an internal error and the
                    // protection was never registered.
                    DiscountType discountType = discountType(resolveValue(player, "discount.type"));

                    if (discountType == null) {
                        // no usable type: fall back to the default, TOTAL, which
                        // is also what the configuration documents
                        discountType = DiscountType.TOTAL;
                    }

                    // The unique id of the discount. Unset means "the one discount
                    // configured here", not "any discount": an empty id used to be
                    // passed to the counter as null, which means "count every
                    // discounted purchase, whoever it was for". Two campaigns priced
                    // at the same newCharge - say a staff perk and a launch offer -
                    // were then one budget: the cheaper campaign's purchases used up
                    // the other one's allowance.
                    String discountId = resolveValue(player, "discount.id");

                    if (discountId.isEmpty()) {
                        discountId = DEFAULT_DISCOUNT_ID;
                    }

                    // Count the protections. Without a database (a failed
                    // startup, or a reload that could not reconnect) the count
                    // cannot be read; zero is the honest answer and keeps the
                    // registration itself working.
                    switch (discountType) {
                        case EXACT:
                            currentProtections = countDiscountedProtections(lwc, player, discountPrice, discountId, false, discountedProtections);
                            break;

                        case TOTAL:
                            currentProtections = lwc.getPhysicalDatabase() == null
                                    ? 0 : lwc.getPhysicalDatabase().getProtectionCount(player.getName());
                            break;

                        case IN_USE:
                            currentProtections = countDiscountedProtections(lwc, player, discountPrice, discountId, true, discountedProtections);
                            break;
                    }

                    if (discountedProtections > currentProtections) {
                        charge = discountPrice;
                        usedDiscount = true;
                    }
                }
            }
        } catch (NumberFormatException e) {
        }

        // resolveDouble() answers -1 for "no node anywhere", and that sentinel is
        // not a price: it used to be charged. Every LWC currency bridge flips the
        // sign of a negative amount (Vault's withdrawPlayer() would otherwise
        // deposit it), so an iconomy.yml without iConomy.charge actually
        // *withdrew one unit* - a price nobody configured - while telling the
        // player "Charged -1", and the history row was written with -1, which
        // every refund path skips (it only pays back charges > 0). The same
        // happened to a discount whose newCharge is unset while the discount
        // itself is active.
        if (charge < 0) {
            warnOnce("charge:" + charge, "LWC-iConomy: the price resolved to " + charge
                    + ", which means iConomy.charge (or discount.newCharge, or a block override) is not set or is negative. Nothing negative is a price, so the protection is free; set the value to charge for it.");

            charge = 0;
            usedDiscount = false;
        }

        // used for price cache. For /centity this is the block the entity stands
        // on: the registration stores those coordinates, and cacheKey() rebuilds
        // the very same location in POST_REGISTRATION, because the protection of
        // an entity has no block to read it back from
        Location location = block.getLocation();

        // It's free!
        if (charge == 0) {
            player.sendMessage(Colors.Green + "This one's on us!");

            // an entry must never survive this handler: it is only removed in
            // POST_REGISTRATION, which does not fire for a free protection, so
            // the map kept one Location per free chest for the uptime of the
            // server - and a *later* protection on the same block could pick up
            // the old price
            priceCache.remove(location);

            return;
        }

        // cache the charge momentarily
        if (lwc.isHistoryEnabled()) {
            priceCache.put(location, System.currentTimeMillis() + ":" + (usedDiscount ? "d" : "") + charge);
            sweepPriceCache();
        }

        // charge them
        if (charge != 0) {
            if (!currency.canAfford(player, charge)) {
                player.sendMessage(Colors.Red + "You do not have enough " + currency.getMoneyName() + " to buy an LWC protection.");
                player.sendMessage(Colors.Red + "The balance required for an LWC protection is: " + currency.format(charge));

                // remove from cache
                priceCache.remove(location);
                event.setCancelled(true);
                return;
            }

            // remove the money from their account
            currency.removeMoney(player, charge);
            player.sendMessage(Colors.Green + "Charged " + currency.format(charge) + (usedDiscount ? (Colors.Red + " (Discount)" + Colors.Green) : "") + " for an LWC protection. Thank you.");
            return;
        }

    }

    /**
     * The online player a stored history/owner value points at.
     * <p/>
     * The player column holds a UUID for everything written since the UUID
     * switch, and {@code Bukkit.getPlayer(String)} only understands a name - so
     * this lookup answered null for every refund and the money was silently
     * never given back. Both spellings are resolved here.
     *
     * @param stored a player name or a UUID in string form
     * @return the online player, or null
     */
    private Player findPlayer(String stored) {
        if (stored == null || stored.trim().isEmpty()) {
            return null;
        }

        String value = stored.trim();

        if (com.griefcraft.util.UUIDRegistry.isValidUUID(value)) {
            try {
                Player player = Bukkit.getServer().getPlayer(java.util.UUID.fromString(com.griefcraft.util.UUIDRegistry.normalizeUUID(value)));

                if (player != null) {
                    return player;
                }
            } catch (IllegalArgumentException e) {
                // not a usable UUID after all, fall through to the name lookup
            }
        }

        return Bukkit.getServer().getPlayerExact(value);
    }

    /**
     * Resolve a configuration node for a player. Tries nodes in this order:
     * <pre>
     * players.PLAYERNAME.node
     * groups.GROUPNAME.node
     * iConomy.node
     * </pre>
     *
     * @param player
     * @param node
     * @param sortHighest
     * @return
     */
    private int resolveInt(Player player, String node, boolean sortHighest) {
        double value = resolveDouble(player, node, sortHighest);

        // a truncating cast turned "discount.amount: 2.9" into 2 without a word.
        // Rounding is what an owner means by 2.9 (and by 0.5, which used to become
        // a limit of 0, i.e. no discount at all).
        if (value < 0) {
            return -1;
        }

        return (int) Math.round(value);
    }

    /**
     * Resolve a configuration node for a player. Tries nodes in this order:
     * <pre>
     * players.PLAYERNAME.node
     * groups.GROUPNAME.node
     * iConomy.node
     * </pre>
     *
     * @param player
     * @param node
     * @param sortHighest sort values by highest value
     * @return
     */
    private double resolveDouble(Player player, String node, boolean sortHighest) {
        LWC lwc = LWC.getInstance();
        double value = -1;
        
        // the sort flag changes the answer for a player in more than one group
        // ("charge" takes the lowest, "discount.amount" the highest), and it was
        // not part of the key: whichever call came first decided the price for
        // both, for the whole uptime of the server
        String cacheKey = "resolve-" + player.getName() + ":" + node + ":" + sortHighest;

        // read once: /lwc admin reload clears this map from the main thread while
        // a registration on another thread resolves a price, and the null between
        // containsKey() and get() threw a NullPointerException out of the handler.
        //
        // get() pops (removes) the entry, deliberately: unlike priceCache, this
        // map has no clock, so an entry written by an older copy of this class
        // (a reload does not unload plugin classes) was read back forever - a
        // stale price that /lwc admin reload cleared only until that instance
        // cached it again. Every hit is a miss here, which costs one lookup
        // through the config; the map still does its real job, collapsing the
        // player -> group -> global walk for the calls inside one handler.
        String cached = cache.remove(cacheKey);

        if (cached != null) {
            try {
                return Double.parseDouble(cached);
            } catch (NumberFormatException e) {
                // never written by us, but a broken entry must not kill the price
                cached = null;
            }
        }

        // try the player
        //
        // A configured 0 is a value, not "unset": it used to be compared against
        // the -1 sentinel only, so a player whose price was set to 0 fell through
        // to their group and the global price and paid that instead. The
        // conversion asks the same question as the comparison below - "is there a
        // number here" - which is what the sentinel was standing in for.
        Double configured = parseDouble(configuration.getString("players." + player.getName() + "." + node));

        if (configured != null) {
            value = configured;
        }

        // try their groups
        //
        // All of them, not only until the first one answers: the old loop was
        // entered under "value == -1" and the first group it found set the value,
        // so "the lowest of the player's groups" was really "the first group the
        // permission plugin happened to list". A player in a cheap and an
        // expensive group was charged whichever came first.
        for (String groupName : lwc.getPermissions().getGroups(player)) {
            if (groupName == null || groupName.isEmpty()) {
                continue;
            }

            Double v = parseDouble(map("groups." + groupName + "." + node, null));

            if (v == null) {
                // not set for this group (or not a number at all)
                continue;
            }

            // check the value. A negative price is a value the owner typed: it is
            // not silently replaced by the next group's. The old "v < 0 ->
            // continue" skipped -5 and charged the global price, which looks
            // exactly like the setting having been ignored.
            if (value == -1 || (sortHighest ? v > value : v < value)) {
                value = v;
            }
        }

        // if all else fails, use master
        if (value == -1) {
            Double global = parseDouble(map("iConomy." + node, null));

            if (global != null) {
                value = global;
            }
        }

        // one line per node and player, not per purchase: the result is cached
        // (see above), so this cannot flood the log
        if (value < 0) {
            warnOnce("resolve:" + node, "LWC-iConomy: " + node + " resolved to " + value
                    + ", which is only possible when it is not set in iconomy.yml (or set to a negative number). Nothing negative is a price; the caller treats this as \"not configured\".");
        }

        cache.put(cacheKey, Double.toString(value));
        return value;
    }

    /**
     * Nodes this instance has already complained about.
     */
    private final Set<String> warned = Collections.synchronizedSet(new HashSet<String>());

    /**
     * Log a misconfiguration once per node, not once per purchase.
     * <p/>
     * The two places that notice a nonsense price are reached on the main thread
     * for every protection a player registers; a broken iconomy.yml on a busy
     * server would otherwise print the same line hundreds of times an hour, and
     * the line that says what is wrong gets lost in itself.
     *
     * @param key what is being complained about
     * @param message the message
     */
    private void warnOnce(String key, String message) {
        if (warned.add(key)) {
            logger.warning(message);
        }
    }

    /**
     * Parse a configuration value as a number.
     * <p/>
     * The "-1 means unset" convention is the reason this exists: a configured 0
     * or a negative price is a number like any other, and only a missing (or
     * unreadable) node has no answer. Comparing against -1 instead discarded
     * every zero and every negative value the owner had actually written.
     *
     * @param raw the raw configuration value, may be null
     * @return the number, or null when there is none
     */
    private Double parseDouble(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }

        try {
            return Double.valueOf(Double.parseDouble(raw.trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Resolve the configured discount type.
     * <p/>
     * {@code DiscountType.valueOf()} assumes its argument is an enum constant,
     * but the value is free text out of iconomy.yml and out of a permission
     * node. An empty (or misspelled) one threw IllegalArgumentException - not a
     * NumberFormatException - which escaped the catch in the registration
     * handler, so ModuleLoader reported an internal error and the player's
     * protection was never registered.
     *
     * @param value the configured value, may be null or empty
     * @return the matching type, never null (falls back to the default, TOTAL)
     */
    private static DiscountType discountType(String value) {
        DiscountType type = StringUtil.parseEnum(DiscountType.class, value);

        return type != null ? type : DiscountType.TOTAL;
    }

    /**
     * Resolve a configuration node for a player. Tries nodes in this order:
     * <pre>
     * players.PLAYERNAME.node
     * groups.GROUPNAME.node
     * iConomy.node
     * </pre>
     *
     * @param player
     * @param node
     * @return
     */
    private String resolveValue(Player player, String node) {
        LWC lwc = LWC.getInstance();

        // resolve the limits type
        String value;

        if (player == null) {
            // the owner may be offline, and getBukkitOwner() then returns null;
            // fall back to the default value instead of throwing. map() can
            // return null itself, and callers expect a non-null string.
            String fallback = map("iConomy." + node, null);
            return fallback != null ? fallback : "";
        }

        // try the player
        value = configuration.getString("players." + player.getName() + "." + node, null);

        // try permissions
        //
        // The first group that answered decided, regardless of where it sat in
        // the list the permission plugin returned - and that order is not
        // guaranteed. This is the same defect resolveDouble() had for prices:
        // "the player's group setting" was really "whichever group came first".
        // The groups are ranked here, so the answer is the same on every call:
        //   discount.* -> the highest value (the friendliest discount), because a
        //                 discount is per player and the most generous one is the
        //                 one that was meant for them;
        //   everything else -> the first group in the permission plugin's order,
        //                 which is its own ranking (primary group first), and is
        //                 what an owner reading iconomy.yml expects.
        List<String> groups = lwc.getPermissions().getGroups(player);

        if (value == null) {
            if (node.startsWith("discount.")) {
                double best = -1;

                for (String groupName : groups) {
                    if (groupName == null || groupName.isEmpty()) {
                        continue;
                    }

                    String candidate = map("groups." + groupName + "." + node, null);

                    if (candidate == null || candidate.isEmpty()) {
                        continue;
                    }

                    try {
                        double numeric = Double.parseDouble(candidate);

                        if (numeric > best) {
                            best = numeric;
                            value = candidate;
                        }
                    } catch (NumberFormatException e) {
                        // not a number (discount.type / discount.id): fall back to
                        // the permission plugin's own order
                        if (value == null) {
                            value = candidate;
                        }
                    }
                }
            } else {
                for (String groupName : groups) {
                    if (groupName == null || groupName.isEmpty()) {
                        continue;
                    }

                    String candidate = map("groups." + groupName + "." + node, null);

                    if (candidate != null && !candidate.isEmpty()) {
                        value = candidate;
                        break;
                    }
                }
            }
        }

        // if all else fails, use master
        if (value == null) {
            value = map("iConomy." + node, null);
        }

        return value != null && !value.isEmpty() ? value : "";
    }

    /**
     * Read a configuration node, falling back to the global (iConomy.*) one.
     * <p/>
     * Two things were wrong here and both were silent:
     * <ul>
     * <li>{@code getString(path, defaultValue)} does not merely read: when the
     * node is missing it <b>writes the default into the config</b>. Asking for
     * {@code groups.SomeGroup.charge} with "-1" therefore created that group and
     * that node in memory - and since the very next read finds it, every group
     * the server merely asked about stayed in the config, at the default value,
     * shadowing the fallback. The read now uses {@code getString(path)}, which
     * only reads;</li>
     * <li>the fallback re-read the same node from {@code iConomy.*} on top of the
     * caller's own fallback, so a group lookup could answer with the global price
     * the caller had already rejected.</li>
     * </ul>
     *
     * @param path the node to read
     * @param defaultValue the value to answer when the node is missing
     * @return the node, or the default value
     */
    private String map(String path, String defaultValue) {
        String value = configuration.getString(path);

        return value != null ? value : defaultValue;
    }

    /**
     * Load the transaction rows that can matter to one player.
     * <p/>
     * The discount counter and the refund path both need "the purchases of this
     * player", and the old way to get them was {@code protection
     * .getRelatedHistory(TRANSACTION)} - {@code SELECT * ... WHERE player = ?
     * ORDER BY id DESC} with no LIMIT, i.e. one row per protection the player
     * ever bought, parsed and held in memory on the main thread, once per chest
     * placed. This loader pages through the same rows ({@link #HISTORY_SCAN_PAGES}
     * pages of {@link #HISTORY_SCAN_PAGE_SIZE}) and keeps only the ones a caller
     * can act on:
     * <ul>
     * <li>{@code type == TRANSACTION};</li>
     * <li>{@code charge > 0} - the refund path skips a row with no charge, and
     * the discount counter only compares charges;</li>
     * <li>{@code status == ACTIVE}, when asked - {@code onPostRemoval()} skips
     * the inactive ones and IN_USE counts active ones only;</li>
     * <li>{@code discount == true}, when only discounted rows are asked for. A
     * row written before the tag existed has no charge to pay back either, so
     * the first rule already keeps the behaviour of
     * {@link #countDiscountedProtections}, which counts it against the default
     * discount.</li>
     * </ul>
     * The caller's own filter still runs over the result, so the answer is the
     * same; the difference is how much of the history is ever parsed.
     *
     * @param lwc the LWC instance
     * @param player the player whose history is read
     * @param activeOnly only rows still in force
     * @param discountedOnly only rows that were bought at a discounted price
     * @param limit the most rows to return
     * @return the matching rows, newest first
     */
    private List<History> loadTransactions(LWC lwc, Player player, boolean activeOnly, boolean discountedOnly, int limit) {
        LWCPlayer lwcPlayer = lwc.wrapPlayer(player);
        List<History> matches = new ArrayList<History>();
        int rows = 0;

        // wrapPlayer() answers null for the console and for a player whose
        // wrapper had already gone, and the paged history read below then threw
        // an NPE out of the registration handler (the discount was active, so
        // every single chest a player placed went through this)
        if (lwcPlayer == null || limit <= 0) {
            return matches;
        }

        int page;

        for (page = 1; page <= HISTORY_SCAN_PAGES; page++) {
            List<History> related = lwcPlayer.getRelatedHistory(page);

            if (related.isEmpty()) {
                break;
            }

            for (History history : related) {
                if (history.getType() != History.Type.TRANSACTION) {
                    continue;
                }

                if (history.getDouble("charge") <= 0) {
                    continue;
                }

                if (activeOnly && history.getStatus() != History.Status.ACTIVE) {
                    continue;
                }

                if (discountedOnly && !history.getBoolean("discount")) {
                    continue;
                }

                matches.add(history);

                if (matches.size() >= limit) {
                    return matches;
                }
            }

            rows += related.size();

            if (related.size() < HISTORY_SCAN_PAGE_SIZE) {
                break;
            }
        }

        if (rows > 0 && page > HISTORY_SCAN_PAGES) {
            // only when the scan actually ran out of pages (a shorter history is
            // complete), and once per player rather than once per registration
            warnOnce("history:" + player.getName(), "LWC-iConomy: only the newest " + rows
                    + " history rows of " + player.getName() + " were examined");
        }

        return matches;
    }

    /**
     * How many of the player's discounted purchases count against a discount.
     * <p/>
     * Every run used to load the player's <b>entire</b> transaction history into
     * memory only to throw almost all of it away: {@code getRelatedHistory()}
     * is {@code SELECT * … WHERE player = ? ORDER BY id DESC} with no LIMIT, and
     * that is one row per protection the player ever bought. It ran on every
     * protection registration, on the main thread. On a server with 50 000 rows
     * per player that is a second of frozen ticks per chest, and the count can
     * never exceed {@code discount.amount} anyway.
     * <p/>
     * {@code amount} bounds the scan: past that many counted purchases the answer
     * only has to say "more than the limit", never the exact number. Note that
     * the rows are read newest first, so the cheapest fix - a LIMIT - would have
     * been wrong: the older part of the history is the part that holds the ones
     * this limit cares about.
     *
     * @param lwc the LWC instance
     * @param player the player
     * @param discountPrice the discounted price, i.e. what a discounted purchase cost
     * @param discountId the discount the purchases must belong to, or null for any
     * @param onlyCountActiveTransactions count only purchases still in force (IN_USE)
     * @param amount the most that can matter; the scan stops once it is reached
     * @return the number of matching purchases, capped at amount
     */
    private int countDiscountedProtections(LWC lwc, Player player, double discountPrice, String discountId, boolean onlyCountActiveTransactions, int amount) {
        int counted = 0;

        // One loader for the discount and refund paths: it pages through the
        // history and keeps only the rows that can matter (charged, still in
        // force if asked, discounted). This used to be a walk over the player's
        // whole history, in memory, on the main thread, once per registration.
        // It also stops as soon as the caller's question is answered.
        List<History> related = loadTransactions(lwc, player, onlyCountActiveTransactions, true, Integer.MAX_VALUE);

        for (History history : related) {
            // The discount this purchase belongs to. Rows written before the id
            // was recorded have no tag: they belong to whatever discount was
            // configured at the time, which is the default one.
            if (discountId != null) {
                String stored = history.hasKey("discountId") ? history.getString("discountId") : DEFAULT_DISCOUNT_ID;

                if (!stored.equals(discountId)) {
                    continue;
                }
            }

            // obtain the charge
            double charge = history.getDouble("charge");

            if (charge == discountPrice) {
                counted++;

                // the caller only compares with "> amount"
                if (counted >= amount) {
                    return counted;
                }
            }
        }

        // A player whose discounted purchases are buried deeper than the scan
        // reaches gets the answer "fewer than requested". That is the safe
        // direction for the limit, and the loader already warns that the history
        // was truncated. This used to log the same thing again, and it logged it
        // *unconditionally*: a player with three rows in their history, i.e. the
        // scan complete, was told on every single chest they placed that their
        // older purchases had been ignored.
        return counted;
    }

}
