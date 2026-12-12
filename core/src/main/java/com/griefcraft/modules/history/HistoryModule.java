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
 * THIS SOFTWARE IS PROVIDED BY TYLER BLAIR ''AS IS'' AND ANY EXPRESS OR IMPLIED
 * WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND
 * FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL TYLER BLAIR OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
 * ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF
 * ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 * The views and conclusions contained in the software and documentation are those of the
 * authors and should not be interpreted as representing official policies, either expressed
 * or implied, of Tyler Blair.
 */

package com.griefcraft.modules.history;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Action;
import com.griefcraft.model.History;
import com.griefcraft.model.LWCPlayer;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCBlockInteractEvent;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.scripting.event.LWCProtectionInteractEvent;
import com.griefcraft.util.Colors;
import com.griefcraft.util.TimeUtil;
import com.griefcraft.util.UUIDRegistry;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class HistoryModule extends JavaModule {

    /**
     * Amount of history items to show per page
     */
    public static final int ITEMS_PER_PAGE = 15;

    /**
     * History tool
     */
    @Override
    public void onProtectionInteract(LWCProtectionInteractEvent event) {
        if (event.getResult() != DEFAULT) {
            return;
        }

        if (!event.hasAction("history")) {
            return;
        }

        LWC lwc = event.getLWC();
        Player player = event.getPlayer();
        Protection protection = event.getProtection();

        historyTool(lwc, player, protection.getWorld(), protection.getX(), protection.getY(), protection.getZ());
        event.setResult(Result.CANCEL);
        lwc.removeModes(player);
    }

    @Override
    public void onBlockInteract(LWCBlockInteractEvent event) {
        if (event.getResult() != DEFAULT) {
            return;
        }

        if (!event.hasAction("history")) {
            return;
        }

        LWC lwc = event.getLWC();
        Block block = event.getBlock();
        Player player = event.getPlayer();

        // The history table has no world column, and this lookup used to be by
        // x/y/z only: clicking an unprotected block in one world listed the
        // transactions of a protection at the same coordinates in *any* world.
        // Ask for the rows of this world first - the caller's world is known
        // here, it is only the row that cannot store it.
        historyTool(lwc, player, block.getWorld() == null ? null : block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ());
        event.setResult(Result.CANCEL);
        lwc.removeModes(player);
    }

    /**
     * Read the page number stored in the "history" action.
     * <p/>
     * The page is free-form text: it is written by LWC itself, but an action can
     * also be left over from an older build, put there by another plugin, or
     * hand-edited. Two bugs came out of trusting it:
     * <ul>
     * <li>a value that is not a number (and a missing data, which parses as
     * null) threw NumberFormatException out of the click handler;</li>
     * <li>a negative value parses perfectly well, so it survived and the only
     * bound checked afterwards was the upper one - the lookup then indexed the
     * history list with a negative position and threw
     * IndexOutOfBoundsException, again out of the click handler, because the
     * comment above the check claimed the negative case was impossible.</li>
     * </ul>
     *
     * @param pageData the action data, may be null
     * @return the page index, never negative
     */
    static int parsePage(String pageData) {
        int page;

        try {
            page = pageData == null ? 0 : Integer.parseInt(pageData.trim());
        } catch (NumberFormatException e) {
            return 0;
        }

        return page < 0 ? 0 : page;
    }

    /**
     * History tool logic
     *
     * @param player
     * @param x
     * @param y
     * @param z
     */
    private void historyTool(LWC lwc, Player player, String world, int x, int y, int z) {
        LWCPlayer lwcPlayer = lwc.wrapPlayer(player);
        Action action = lwcPlayer.getAction("history");

        if (action == null) {
            player.sendMessage(Colors.Red + "History action is null!");
            return;
        }

        // the current "page"
        int page = parsePage(action.getData());

        // load the history objects for the protection
        List<History> relatedHistory = null;

        // the tool stays armed across "/lwc admin reload database" and a disable:
        // without a database there is no history to show
        if (lwc.getPhysicalDatabase() == null) {
            player.sendMessage(Colors.Red + "LWC is not connected to a database right now.");
            return;
        }

        if (lwc.isAdmin(player)) {
            relatedHistory = lwc.getPhysicalDatabase().loadHistory(x, y, z);
        } else {
            relatedHistory = lwc.getPhysicalDatabase().loadHistory(player.getName(), x, y, z);
        }

        relatedHistory = filterByWorld(lwc, relatedHistory, world);

        // the loader answers an empty list, never null, but the world filter is
        // free to answer the null it was handed: a null here used to throw an
        // NPE out of the click handler instead of saying "no results"
        if (relatedHistory == null) {
            relatedHistory = new ArrayList<History>();
        }

        // the page of an action that outlived its history (rows deleted by
        // /lwc admin cleanup, a filter that dropped the last page) is past the
        // end of the list: fall back to the first page instead of the throw
        if (page >= relatedHistory.size()) {
            page = 0;
        }

        // No results
        if (relatedHistory.size() == 0) {
            lwc.sendLocale(player, "lwc.noresults");
            return;
        }

        // The relevent history object
        History history = relatedHistory.get(page);

        // Uh-oh! This normally will not happen (?)
        if (history == null) {
            lwcPlayer.removeAllActions();
            lwcPlayer.sendMessage("Refusing to send null history object");
            return;
        }

        // Make sure they can access it
        if (!lwc.isAdmin(player) && !isHistoryOwner(history, player.getName(), player.getUniqueId())) {
            return;
        }

        // Send the header
        lwcPlayer.sendMessage("History tool: Page " + (page + 1) + "/" + relatedHistory.size());

        // Send the details
        sendDetails(player, history);

        // Remember the next page on the action the player still has. getAction()
        // answers the live object, and the player can retype /lwc confirm (or
        // /lwc history) while this runs: writing through a stale reference then
        // resurrected an action that had just been removed, so the tool stayed
        // armed with a page number nobody asked for.
        Action live = lwcPlayer.getAction("history");

        if (live != null) {
            live.setData(page + 1 >= relatedHistory.size() ? "0" : Integer.toString(page + 1));
        }
    }

    /**
     * Drop the rows that belong to a protection in another world.
     * <p/>
     * {@code history} stores no world, so the lookup itself cannot filter. Every
     * row does carry the protection id, and a protection that still exists knows
     * its world - which is enough for the only case where the tool is wrong:
     * a block at the same coordinates in a different world. A row whose
     * protection is gone (the protection was destroyed, which is exactly what the
     * tool is used for) has nothing to compare against and is kept.
     *
     * @param lwc    the plugin instance
     * @param rows   the rows loaded for these coordinates
     * @param world  the world the player clicked in, may be null
     * @return the rows that may belong to this block
     */
    static List<History> filterByWorld(LWC lwc, List<History> rows, String world) {
        if (rows == null || rows.isEmpty() || world == null) {
            return rows;
        }

        List<History> filtered = new ArrayList<History>(rows.size());

        for (History history : rows) {
            if (history == null) {
                continue;
            }

            Protection protection = history.getProtection();

            // no protection row (already removed): the only thing tying this row
            // to a place is x/y/z, and the tool exists to show exactly those
            if (protection == null || protection.getWorld() == null || world.equals(protection.getWorld())) {
                filtered.add(history);
            }
        }

        return filtered;
    }

    /**
     * Send the history list to a player
     *
     * @param sender
     * @param relatedHistory
     * @param page
     * @param maxPages
     * @param historyCount
     */
    public void sendHistoryList(CommandSender sender, List<History> relatedHistory, int page, int maxPages, int historyCount) {
        String format = "%4s%12s%12s%12s";

        // Header
        LWC.getInstance().sendLocale(sender, "lwc.history.list", "header", String.format(format, "Id", "Player", "Type", "Status"), "size", relatedHistory.size(),
                "page", page, "totalpages", maxPages, "totalhistory", historyCount);

        // Send all that is found to them.
        //
        // The player column holds a UUID for everything written since the UUID
        // switch, and the listing printed it raw: /lwc history showed
        // "069a79f4-44e9-4726-a5be-fca90e38aaf5" instead of a name. Older rows
        // hold a name, which formatPlayerName() passes through unchanged.
        for (History history : relatedHistory) {
            sender.sendMessage(String.format(format, ("" + history.getId()),
                    UUIDRegistry.formatPlayerName(history.getPlayer()), history.getType(), history.getStatus()));
        }
    }

    /**
     * Does this history row belong to the player?
     * <p/>
     * The player column holds the same key the protection rows use, i.e. a UUID
     * for everything written since the UUID switch (LWCPlayer.createHistoryObject
     * and PhysDB.registerProtection both store UUIDRegistry.toStorageKey(...)).
     * Comparing that against player.getName() therefore answered "no" for every
     * player on a current build: /lwc details and the history tool refused to
     * show their own entries. Both spellings are accepted instead, the same way
     * the database lookups do it.
     *
     * @param history the history row
     * @param player  the player asking
     * @return TRUE if the row belongs to the player
     */
    static boolean isHistoryOwner(History history, String playerName, java.util.UUID playerUuid) {
        if (history == null) {
            return false;
        }

        return isHistoryOwner(history.getPlayer(), playerName, playerUuid);
    }

    /**
     * Does a stored history player value belong to this player?
     *
     * @param stored     the value in the history row's player column
     * @param playerName the player's name, may be null on 1.7.10
     * @param playerUuid the player's UUID, may be null
     * @return TRUE if the row belongs to the player
     */
    static boolean isHistoryOwner(String stored, String playerName, java.util.UUID playerUuid) {
        if (stored == null) {
            return false;
        }

        if (playerName != null && stored.trim().equalsIgnoreCase(playerName.trim())) {
            return true;
        }

        if (playerUuid == null) {
            return false;
        }

        String uuid = playerUuid.toString();

        if (stored.trim().equalsIgnoreCase(uuid)) {
            return true;
        }

        // a UUID stored without dashes must match the dashed form of the player
        String normalized = com.griefcraft.util.UUIDRegistry.normalizeUUID(stored.trim());

        return normalized != null && normalized.equalsIgnoreCase(uuid);
    }

    /**
     * The name of the server's currency, for the message placeholders.
     * <p/>
     * Both history lines used to call {@code lwc.getCurrency().getMoneyName()}
     * directly. The handler is initialised to {@code NoCurrency} now, but this
     * module is also driven by the public API (an event can be dispatched by
     * another plugin with any LWC instance, and the getter is documented as
     * nullable), so the lookup is kept in one place that answers an empty name
     * instead of dereferencing whatever it is handed.
     *
     * @param lwc the plugin instance
     * @return the currency name, never null
     */
    static String moneyName(LWC lwc) {
        if (lwc == null || lwc.getCurrency() == null) {
            return "";
        }

        String name = lwc.getCurrency().getMoneyName();

        return name == null ? "" : name;
    }

    /**
     * Send history details to a player
     *
     * @param sender
     * @param history
     */
    private void sendDetails(CommandSender sender, History history) {
        LWC lwc = LWC.getInstance();
        Protection protection = history.getProtection(); // If the protection still exists, that is

        // if it was removed, hide the protection (if they're using SQLite, primary keys are reused)
        if (history.hasKey("destroyer")) {
            protection = null;
        }

        lwc.sendLocale(sender, "lwc.history.details.header", "id", history.getId(), "player", UUIDRegistry.formatPlayerName(history.getPlayer()),
                "location", String.format("[%d %d %d]", history.getX(), history.getY(), history.getZ()),
                "status", history.getStatus(), "type", history.getType(),
                "protection", (protection == null ? "n/a" : protection),
                "creator", history.getString("creator"),
                "currencyname", moneyName(lwc));
        if (history.hasKey("destroyer")) {
            lwc.sendLocale(sender, "lwc.history.details.destroyer", "player", history.getString("destroyer"));
        }

        // New line!
        sender.sendMessage(" ");

        // If it had an economy charge, show it
        if (history.hasKey("charge")) {
            // the bind name has to match the placeholder of the message: the
            // text of lwc.history.details.econcharge uses %currencyname%, while
            // this call bound "moneyname" - so the currency name was never
            // substituted and every entry with a charge ended with a literal
            // "%currencyname%" on screen, in every language, because all of them
            // carry the same placeholder.
            lwc.sendLocale(sender, "lwc.history.details.econcharge", "charge", history.getDouble("charge"), "currencyname", moneyName(lwc),
                    "discount",
                    // Rest your eyes and avoid the line two lines below
                    // Its format: Yes|No (ID)  -- (ID) is only shown if Yes is shown.
                    ((history.hasKey("discount") ? (Colors.Red + "Yes") : (Colors.Yellow + "No")) + Colors.Yellow + " " + /* Discount id */ (history.hasKey("discountId") ? ("(" + history.getString("discountId") + ")") : "")));
        }

        // Show the creation date
        String creation = null;

        if (history.getTimestamp() > 0) {
            creation = new Date(history.getTimestamp() * 1000L).toString();
        }

        lwc.sendLocale(sender, "lwc.history.details.dates", "date", (creation == null ? "Unknown" : creation));

        // Only show how long ago it was if we know when it was created
        if (creation != null) {
            lwc.sendLocale(sender, "lwc.history.details.timeago", "time", TimeUtil.timeToString(history.getTimestamp()));
        }

        // if its been removed, it most likely will have this key
        if (history.hasKey("destroyer")) {
            // When it was removed
            String destroyerTime = history.getString("destroyerTime");
            long destroyed = 0L;

            // parse it if it's found; the metadata is free-form text in the
            // database, and a value that is not a number used to throw
            // NumberFormatException out of /lwc history
            if (!destroyerTime.isEmpty()) {
                try {
                    destroyed = Long.parseLong(destroyerTime.trim());
                } catch (NumberFormatException e) {
                    destroyed = 0L;
                }
            }

            // Parse a date to show
            String absoluteDestroyDate = destroyed > 0 ? new Date(destroyed * 1000L).toString() : "Unknown";
            String relativeDestroyDate = destroyed > 0 ? TimeUtil.timeToString(destroyed) : "Unknown";

            // Send the exact time if known
            lwc.sendLocale(sender, "lwc.history.details.destroyed", "date", absoluteDestroyDate);

            // If there's a relative date available, display it :D
            if (destroyed > 0) {
                lwc.sendLocale(sender, "lwc.history.details.timeago", "time", relativeDestroyDate);
            }
        }
    }

    /**
     * Called when /lwc details or /lwc d is used.
     *
     * @param event
     */
    private void doDetailsCommand(LWCCommandEvent event) {
        LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();
        String[] args = event.getArgs();
        event.setCancelled(true);

        // We MUST have an argument ..!
        if (args.length < 1) {
            lwc.sendSimpleUsage(sender, "/lwc details <HistoryId>");
            return;
        }

        // Load it ..
        int historyId;

        try {
            historyId = Integer.parseInt(args[0]);
        } catch (NumberFormatException e) {
            lwc.sendLocale(sender, "lwc.noresults");
            return;
        }

        // "/lwc details" right after a database reload that could not reconnect
        // (or on a server whose startup connect failed) dereferenced the null
        // database instead of saying there is no history to show
        if (lwc.getPhysicalDatabase() == null) {
            lwc.sendLocale(sender, "lwc.noresults");
            return;
        }

        // Try and load the history object
        History history = lwc.getPhysicalDatabase().loadHistory(historyId);

        if (history == null) {
            lwc.sendLocale(sender, "lwc.noresults");
            return;
        }

        // Can they access it?
        if (!lwc.isAdmin(sender)) {
            if (sender instanceof Player) {
                // verify they actually OWN the history object; a row without a
                // player (deleted account, hand-edited row) belongs to nobody
                Player senderPlayer = (Player) sender;

                if (!isHistoryOwner(history, senderPlayer.getName(), senderPlayer.getUniqueId())) {
                    // Make them think no results were found
                    lwc.sendLocale(sender, "lwc.noresults");
                    return;
                }
            }
        }

        // Tell them about it!
        sendDetails(sender, history);
    }

    /**
     * Called when /lwc history or /lwc h is used.
     *
     * @param event
     */
    private void doHistoryCommand(LWCCommandEvent event) {
        LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();
        String[] args = event.getArgs();
        event.setCancelled(true);

        // Some vars we'll use more later on
        boolean isWildcard = false;
        int page = 1;
        int historyCount = 0;
        int pageCount = 0;

        // If it's the console without arguments, lookup for every player
        if (!(sender instanceof Player) && args.length == 0) {
            isWildcard = true;
        }

        // The player name to try to parse
        String playerName = null;

        // check for page number
        if (args.length > 0) {
            try {
                page = Integer.parseInt(args[0]);

                if (args.length > 1) {
                    playerName = args[1];
                }
            } catch (NumberFormatException e) {
                playerName = args[0];

                // look for page number
                if (args.length > 1) {
                    try {
                        page = Integer.parseInt(args[1]);
                    } catch (NumberFormatException ex) {
                    }
                }
            }
        }

        // check for player string
        if (playerName != null) {
            // Are they an admin, to be able to do that?
            if (!lwc.isAdmin(sender)) {
                // Nope, go away!
                lwc.sendLocale(sender, "protection.accessdenied");
                return;
            } else {
                // Using a wildcard?
                if (playerName.equals("*")) {
                    isWildcard = true;
                }
            }
        } else {
            // if they're a player, look themselves up
            if (sender instanceof Player) {
                playerName = ((Player) sender).getName();
            }
        }

        // Check if a player was STILL not found and just apply defaults if so
        if (playerName == null) {
            if (!(sender instanceof Player)) {
                isWildcard = true;
            } else {
                playerName = ((Player) sender).getName();
            }
        }

        // A page number comes straight from the command line: "/lwc history 0"
        // and "/lwc history -3" produced a negative SQL offset, and a large
        // number overflowed the int multiplication into another negative one
        // ("/lwc history 999999999"). Both were handed to LIMIT as-is, so the
        // page shown had nothing to do with the one asked for.
        if (page < 1) {
            page = 1;
        }

        long offset = (long) (page - 1) * ITEMS_PER_PAGE;

        if (offset > Integer.MAX_VALUE) {
            lwc.sendLocale(sender, "lwc.noresults");
            return;
        }

        // Get the first page; without a database there is nothing to list
        // (the same guard the tool path above already has)
        if (lwc.getPhysicalDatabase() == null) {
            lwc.sendLocale(sender, "lwc.noresults");
            return;
        }

        List<History> relatedHistory;

        if (isWildcard) {
            relatedHistory = lwc.getPhysicalDatabase().loadHistory((int) offset, ITEMS_PER_PAGE);
            historyCount = lwc.getPhysicalDatabase().getHistoryCount();
        } else {
            relatedHistory = lwc.getPhysicalDatabase().loadHistory(playerName, (int) offset, ITEMS_PER_PAGE);
            historyCount = lwc.getPhysicalDatabase().getHistoryCount(playerName);
        }

        // Calculate page count. The old version divided by page*ITEMS_PER_PAGE,
        // i.e. by how many rows the requested page *starts* at, and then counted
        // the remainder up one page at a time - for a large history that loop ran
        // thousands of times, and it still answered with the page you asked for
        // instead of how many pages there are. Round the total up instead.
        if (historyCount > 0) {
            pageCount = (historyCount + ITEMS_PER_PAGE - 1) / ITEMS_PER_PAGE;
        }

        // Were there any usable results?
        if (relatedHistory.size() == 0) {
            lwc.sendLocale(sender, "lwc.noresults");
            return;
        }

        // Is it a valid page? (this normally will NOT happen, with the previous statement in place!)
        if (page > pageCount) {
            lwc.sendLocale(sender, "lwc.noresults");
            return;
        }

        // Send it to them
        sendHistoryList(sender, relatedHistory, page, pageCount, historyCount);
    }

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (event.hasFlag("h", "history")) {
            doHistoryCommand(event);
        } else if (event.hasFlag("d", "details")) {
            doDetailsCommand(event);
        }
    }

}
