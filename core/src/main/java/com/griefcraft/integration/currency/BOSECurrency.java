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
import cosine.boseconomy.BOSEconomy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public class BOSECurrency implements ICurrency {

    /**
     * The BOSEconomy plugin instance
     */
    private BOSEconomy handler;

    /**
     * The economy configuration
     */
    private Configuration configuration = Configuration.load("iconomy.yml");

    /**
     * The server account to use
     */
    private String serverAccount;

    public BOSECurrency() {
        Plugin plugin = Bukkit.getServer().getPluginManager().getPlugin("BOSEconomy");

        // This class is only built when the plugin is present, but a getPlugin()
        // that comes back null (a reload in progress) used to be dereferenced on
        // the next line, out of LWC's whole startup
        if (!(plugin instanceof BOSEconomy)) {
            serverAccount = "";
            return;
        }

        handler = (BOSEconomy) plugin;
        serverAccount = configuration.getString("iConomy.serverBankAccount", "");

        if (serverAccount == null) {
            serverAccount = "";
        }

        // create the bank if it does not exist
        if (!serverAccount.isEmpty() && !handler.bankExists(serverAccount)) {
            handler.createBank(serverAccount);
        }
    }

    public boolean isActive() {
        return handler != null;
    }

    public boolean usingCentralBank() {
        return !serverAccount.isEmpty();
    }

    public String format(double money) {
        if (handler == null) {
            return Double.toString(money);
        }

        return handler.getMoneyFormatted(money);
    }

    public String getMoneyName() {
        if (handler == null) {
            return "";
        }

        return handler.getMoneyName();
    }

    public double getBalance(Player player) {
        if (player == null || handler == null) {
            return 0;
        }

        return handler.getPlayerMoneyDouble(player.getName());
    }

    public boolean canAfford(Player player, double money) {
        return player != null && getBalance(player) >= money;

    }

    public boolean canCentralBankAfford(double money) {
        if (handler == null || !usingCentralBank()) {
            // no bank configured for this currency, the same way the iConomy
            // integrations answer: the refund is paid out of nothing
            return true;
        }

        return handler.getBankMoneyDouble(serverAccount) >= money;
    }

    public double addMoney(Player player, double money) {
        if (player == null || handler == null) {
            return 0;
        }

        // remove the money from the central bank if applicable
        if (usingCentralBank()) {
            if (!canCentralBankAfford(money)) {
                return 0;
            }

            handler.addBankMoney(serverAccount, -money, true);
        }

        handler.addPlayerMoney(player.getName(), money, false);

        return getBalance(player);
    }

    public double removeMoney(Player player, double money) {
        if (player == null || handler == null) {
            return 0;
        }

        // we're removing money, so it should be positive
        if (money < 0) {
            money = -money;
        }

        // The player is charged first, and the server bank is only credited
        // afterwards. It used to be the other way round: the bank was credited
        // even when the player did not have the money, so a player who could not
        // pay still increased the server's balance.
        double balance = getBalance(player);

        if (balance < money) {
            return balance;
        }

        handler.addPlayerMoney(player.getName(), -money, false);

        // add the money to the central bank if applicable
        if (usingCentralBank()) {
            handler.addBankMoney(serverAccount, money, true);
        }

        return getBalance(player);
    }

}
