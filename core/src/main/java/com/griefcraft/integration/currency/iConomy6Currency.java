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
import com.iCo6.iConomy;
import com.iCo6.system.Account;
import com.iCo6.system.Accounts;
import com.iCo6.system.Holdings;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

public class iConomy6Currency implements ICurrency {

    /**
     * The economy configuration.
     * <p/>
     * Read live on every call: {@code /lwc admin reload} re-reads iconomy.yml in
     * place ({@link Configuration#reload()}), so the same instance sees the new
     * values, and the central bank account can be changed without a restart. It
     * is deliberately <b>not</b> cached in a field.
     */
    private final Configuration configuration = Configuration.load("iconomy.yml");

    /**
     * The accounts handle. Cheap to hold: it wraps the plugin's own accounts
     * without touching the database until a method is actually called.
     */
    private final Accounts accounts = new Accounts();

    public iConomy6Currency() {
        // Nothing is looked up here. LWC is load: startup, so onEnable() runs
        // BEFORE iConomy is enabled: its static state (iConomy.Server,
        // iConomy.Database) is still null, and every call into com.iCo.* would
        // hit an uninitialised database and kill the whole plugin before it
        // ever reached the database section. The server bank account is created
        // lazily, on the first use - the bridge already creates the account when
        // it is asked for - so the rest of the behaviour is unchanged.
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
     * <p/>
     * The adapter is chosen before iConomy is enabled (LWC starts first), and the
     * plugin manager hands out the instance of a plugin that is disabled: without
     * this check, isActive() answered "yes" for an iConomy that never finished
     * loading, and the first charge crashed with a null database.
     */
    private boolean iConomyUsable() {
        Plugin plugin = Bukkit.getServer().getPluginManager().getPlugin("iConomy");
        return plugin != null && plugin.isEnabled();
    }

    /**
     * The balance of a holdings handle, across both shapes of iConomy 6.
     * <p/>
     * The vendored iConomy6.jar used to compile against returns a
     * {@code java.lang.Double} from {@code getBalance()}, while the iConomy this
     * plugin actually runs against ships the compatibility wrapper where
     * {@code getBalance()} returns a primitive {@code double}. A direct
     * {@code invokevirtual} against the old descriptor fails with
     * {@code NoSuchMethodError} on the new jar, so the balance is read through
     * reflection and boxed the same way both shapes come back.
     */
    private static double balanceOf(Holdings holdings) {
        if (holdings == null) {
            return 0;
        }

        try {
            Method getBalance = holdings.getClass().getMethod("getBalance");
            Object value = getBalance.invoke(holdings);

            if (value instanceof Number) {
                return ((Number) value).doubleValue();
            }

            // primitive double boxes to Double, Double is a Number: both land here
            return 0;
        } catch (Throwable e) {
            return 0;
        }
    }

    /**
     * The major-currency name list of iConomy, across both shapes of iConomy 6.
     * <p/>
     * The vendored jar compiles against an enum {@code Constants.Nodes.Major},
     * while the new jar ships {@code Nodes.Major} as an {@code Entry}. The field
     * descriptor differs, so a direct {@code getstatic} fails with
     * {@code NoSuchFieldError} on the new jar. Both shapes answer a string list
     * from {@code getStringList()}, and that is what is used here.
     */
    private static List<String> majorNameList() {
        try {
            Class<?> constants = Class.forName("com.iCo6.Constants");
            Class<?> nodes = Class.forName("com.iCo6.Constants$Nodes");
            Field major = nodes.getField("Major");
            Object entry = major.get(null);
            Method getStringList = entry.getClass().getMethod("getStringList");
            Object values = getStringList.invoke(entry);

            if (values instanceof List) {
                List<String> result = new java.util.ArrayList<String>();

                for (Object item : (List<?>) values) {
                    result.add(String.valueOf(item));
                }

                return result;
            }

            return Collections.emptyList();
        } catch (Throwable e) {
            return Collections.emptyList();
        }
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
            return Double.toString(money);
        }
    }

    public String getMoneyName() {
        try {
            // the list is read from iConomy's own configuration; it is empty
            // when iConomy failed to load, and get(1) then threw out of /lwc history
            List<String> majors = majorNameList();

            if (majors == null || majors.size() < 2) {
                return "";
            }

            return majors.get(1);
        } catch (Throwable e) {
            return "";
        }
    }

    public double getBalance(Player player) {
        if (player == null || !iConomyUsable()) {
            return 0;
        }

        try {
            Account account = accounts.get(player.getName());

            if (account == null) {
                return 0;
            }

            return balanceOf(account.getHoldings());
        } catch (Throwable e) {
            return 0;
        }
    }

    public boolean canAfford(Player player, double money) {
        if (player == null || !iConomyUsable()) {
            return false;
        }

        try {
            Account account = accounts.get(player.getName());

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
            Account account = accounts.get(serverAccount());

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
            // the player's account is looked up BEFORE the central bank is touched
            Account account = accounts.get(player.getName());

            if (account == null) {
                return 0;
            }

            // remove the money from the central bank if applicable
            if (usingCentralBank()) {
                if (!canCentralBankAfford(money)) {
                    return 0;
                }

                Account central = accounts.get(serverAccount());

                if (central == null) {
                    return 0;
                }

                central.getHoldings().subtract(money);
            }

            Holdings holdings = account.getHoldings();
            holdings.add(money);

            return balanceOf(holdings);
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

            Account account = accounts.get(player.getName());

            if (account == null) {
                return 0;
            }

            Holdings holdings = account.getHoldings();

            // checked BEFORE the central bank is credited, see iConomy5Currency
            if (!holdings.hasEnough(money)) {
                return balanceOf(holdings);
            }

            // add the money to the central bank if applicable
            if (usingCentralBank()) {
                Account central = accounts.get(serverAccount());

                if (central == null) {
                    return balanceOf(holdings);
                }

                central.getHoldings().add(money);
            }

            holdings.subtract(money);

            return balanceOf(holdings);
        } catch (Throwable e) {
            return 0;
        }
    }

}
