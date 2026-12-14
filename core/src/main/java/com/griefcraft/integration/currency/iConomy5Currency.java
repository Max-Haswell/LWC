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

package com.griefcraft.integration.currency;

import com.griefcraft.integration.ICurrency;
import com.griefcraft.util.config.Configuration;
import com.iConomy.iConomy;
import com.iConomy.system.Account;
import com.iConomy.system.Holdings;
import com.iConomy.util.Constants;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public class iConomy5Currency implements ICurrency {

    /**
     * The economy configuration.
     * <p/>
     * Read live on every call: /lwc admin reload re-reads iconomy.yml in place,
     * so the same instance sees the new values. It is deliberately not cached
     * in a field.
     */
    private final Configuration configuration = Configuration.load("iconomy.yml");

    public iConomy5Currency() {
        // Nothing is looked up here. LWC is load: startup, so iConomy is not
        // enabled yet: every call into com.iConomy.* would hit an
        // uninitialised plugin and kill the whole plugin before it ever reached
        // the database section. The server bank account is created lazily, on
        // the first use - the bridge already creates the account when it is
        // asked for - so the rest of the behaviour is unchanged.
    }

    /**
     * The configured server bank account, or an empty string when the feature is
     * not configured.
     */
    private String serverAccount() {
        String account = configuration.getString("iConomy.serverBankAccount");
        return account == null ? "" : account.trim();
    }

    /**
     * Whether iConomy is actually there and enabled right now.
     */
    private boolean iConomyUsable() {
        Plugin plugin = Bukkit.getServer().getPluginManager().getPlugin("iConomy");
        return plugin != null && plugin.isEnabled();
    }

    public boolean isActive() {
        return iConomyUsable();
    }

    public boolean usingCentralBank() {
        return !serverAccount().isEmpty();
    }

    public String format(double money) {
        try {
            return iConomy.format(money);
        } catch (Throwable e) {
            // iConomy can be disabled while LWC keeps the object: /lwc history
            // prints the money name and the charge without asking isActive()
            return Double.toString(money);
        }
    }

    public String getMoneyName() {
        try {
            return Constants.Major.get(1);
        } catch (Throwable e) {
            return "";
        }
    }

    public double getBalance(Player player) {
        if (player == null || !iConomyUsable()) {
            return 0;
        }

        try {
            Account account = iConomy.getAccount(player.getName());

            if (account == null) {
                return 0;
            }

            return account.getHoldings().balance();
        } catch (Throwable e) {
            return 0;
        }
    }

    public boolean canAfford(Player player, double money) {
        if (player == null || !iConomyUsable()) {
            return false;
        }

        try {
            Account account = iConomy.getAccount(player.getName());

            return account != null && account.getHoldings().hasEnough(money);
        } catch (Throwable e) {
            return false;
        }
    }

    public boolean canCentralBankAfford(double money) {
        if (!usingCentralBank()) {
            return true;
        }

        if (!iConomyUsable()) {
            return false;
        }

        try {
            Account account = iConomy.getAccount(serverAccount());

            return account != null && account.getHoldings().hasEnough(money);
        } catch (Throwable e) {
            return false;
        }
    }

    public double addMoney(Player player, double money) {
        if (player == null || !iConomyUsable()) {
            return 0;
        }

        try {
            // the player's account is looked up BEFORE the central bank is touched:
            // the other way round, a player without an iConomy account made the
            // money leave the server bank and never arrive anywhere
            Account account = iConomy.getAccount(player.getName());

            if (account == null) {
                return 0;
            }

            // remove the money from the central bank if applicable
            if (usingCentralBank()) {
                if (!canCentralBankAfford(money)) {
                    return 0;
                }

                Account central = iConomy.getAccount(serverAccount());

                if (central == null) {
                    return 0;
                }

                central.getHoldings().subtract(money);
            }

            Holdings holdings = account.getHoldings();
            holdings.add(money);

            return holdings.balance();
        } catch (Throwable e) {
            return 0;
        }
    }

    public double removeMoney(Player player, double money) {
        if (player == null || !iConomyUsable()) {
            return 0;
        }

        try {
            // we're removing money, so it should be positive
            if (money < 0) {
                money = -money;
            }

            Account account = iConomy.getAccount(player.getName());

            if (account == null) {
                return 0;
            }

            Holdings holdings = account.getHoldings();

            // Checked BEFORE the central bank is credited. It used to be checked
            // after, so a player who could not pay still had the server bank
            // credited with the amount: every refused purchase created money out of
            // nothing, and the operator's bank balance grew for free.
            if (!holdings.hasEnough(money)) {
                return holdings.balance();
            }

            // add the money to the central bank if applicable
            if (usingCentralBank()) {
                Account central = iConomy.getAccount(serverAccount());

                if (central == null) {
                    // the transfer cannot be completed: charge nobody rather than
                    // take the money from the player and lose it
                    return holdings.balance();
                }

                central.getHoldings().add(money);
            }

            holdings.subtract(money);

            return holdings.balance();
        } catch (Throwable e) {
            return 0;
        }
    }

}