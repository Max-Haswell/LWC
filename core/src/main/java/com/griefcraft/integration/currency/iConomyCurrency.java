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
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The iConomy adapter.
 * <p/>
 * LWC is {@code load: startup}, so its {@code load()} runs BEFORE iConomy is
 * enabled: every call into the plugin hits static state that is still null, and
 * the adapter must not make any call in its constructor. The server bank account
 * is therefore read per call, and every operation is guarded by
 * {@link #iConomyUsable()} and wrapped in a {@code catch (Throwable e)}, so an
 * iConomy that is disabled, crashing or not enabled yet never escapes out of an
 * event handler or a {@code /lwc history} line.
 * <p/>
 * The upstream iConomy 5 and iConomy 6 jars are not vendored into this repository
 * at all: nobody runs them anymore, and they are no longer downloadable. The
 * plugin this adapter targets is <b>our own iConomy fork</b> (Max-Haswell/iConomy),
 * whose binary contract is the {@code com.iCo6.*} compatibility layer the fork
 * ships ({@code com.iCo6.iConomy.format(double)}, {@code com.iCo6.system.Accounts},
 * {@code com.iCo6.system.Account}, {@code com.iCo6.system.Holdings},
 * {@code com.iCo6.Constants.Nodes.Major}). Because the vendored snapshots
 * disagreed with that layer on the descriptor of {@code getBalance()} and the
 * type of {@code Constants.Nodes.Major}, every call here is made through
 * reflection: the same reflection binds both the shape the wrapper documents and
 * the shapes of the vendored snapshots it replaces, and it also survives the
 * fork shipping a different build.
 * <p/>
 * No {@code com.iCo6.*} or {@code com.iConomy.*} class is ever referenced
 * directly, so LWC carries no compile-time dependency on iConomy at all and
 * cannot shadow its classes.
 */
public class iConomyCurrency implements ICurrency {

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
     * The accounts handle, created on first use. Nothing is looked up in the
     * constructor; see the class javadoc.
     */
    private Object accounts;

    public iConomyCurrency() {
        // Nothing is looked up here. LWC is load: startup, so iConomy is not
        // enabled yet: every call into the plugin would hit uninitialised static
        // state and kill the whole plugin before it ever reached the database
        // section. The server bank account is created lazily, on the first use -
        // the compatibility layer creates the account when it is asked for - so
        // the rest of the behaviour is unchanged.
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
     * The wrapper {@code com.iCo6.system.Accounts} instance, or null when the
     * class cannot be reached.
     */
    private Object accounts() {
        if (accounts != null) {
            return accounts;
        }

        try {
            Class<?> wrapper = Class.forName("com.iCo6.system.Accounts");
            return accounts = wrapper.getConstructor().newInstance();
        } catch (Throwable e) {
            return null;
        }
    }

    private Object getAccount(String name) {
        Object accounts = accounts();

        if (accounts == null) {
            return null;
        }

        try {
            Method get = accounts.getClass().getMethod("get", String.class);
            return get.invoke(accounts, name);
        } catch (Throwable e) {
            return null;
        }
    }

    private static Object getHoldings(Object account) {
        if (account == null) {
            return null;
        }

        try {
            Method getHoldings = account.getClass().getMethod("getHoldings");
            return getHoldings.invoke(account);
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * The balance of a holdings handle, across both shapes of the wrapper.
     * <p/>
     * The wrapper used by the current fork returns a primitive {@code double}
     * from {@code getBalance()}, while the vendored snapshots returned a
     * {@code java.lang.Double}; a direct call against the stale descriptor
     * fails with {@code NoSuchMethodError} on the current build, so the balance
     * is read through reflection and boxed the same way both shapes come back.
     */
    private static double balanceOf(Object holdings) {
        if (holdings == null) {
            return 0;
        }

        try {
            Method getBalance = holdings.getClass().getMethod("getBalance");
            Object value = getBalance.invoke(holdings);

            if (value instanceof Number) {
                return ((Number) value).doubleValue();
            }

            return 0;
        } catch (Throwable e) {
            return 0;
        }
    }

    private static boolean hasEnough(Object holdings, double amount) {
        if (holdings == null) {
            return false;
        }

        try {
            Method hasEnough = holdings.getClass().getMethod("hasEnough", double.class);
            Object value = hasEnough.invoke(holdings, amount);
            return Boolean.TRUE.equals(value);
        } catch (Throwable e) {
            return false;
        }
    }

    private static void add(Object holdings, double amount) {
        if (holdings == null) {
            return;
        }

        try {
            Method add = holdings.getClass().getMethod("add", double.class);
            add.invoke(holdings, amount);
        } catch (Throwable e) {
        }
    }

    private static void subtract(Object holdings, double amount) {
        if (holdings == null) {
            return;
        }

        try {
            Method subtract = holdings.getClass().getMethod("subtract", double.class);
            subtract.invoke(holdings, amount);
        } catch (Throwable e) {
        }
    }

    /**
     * The major-currency name list of iConomy, across both shapes of the wrapper.
     * <p/>
     * The vendored snapshots compiled against an enum {@code Constants.Nodes.Major},
     * while the wrapper ships {@code Nodes.Major} as an {@code Entry}; the field
     * descriptor differs, so a direct read fails with {@code NoSuchFieldError}.
     * Both shapes answer a string list from {@code getStringList()}, and that is
     * what is used here.
     */
    private static List<String> majorNameList() {
        try {
            Class<?> nodes = Class.forName("com.iCo6.Constants$Nodes");
            Field major = nodes.getField("Major");
            Object entry = major.get(null);
            Method getStringList = entry.getClass().getMethod("getStringList");
            Object values = getStringList.invoke(entry);

            if (values instanceof List) {
                List<String> result = new ArrayList<String>();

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
            Class<?> wrapper = Class.forName("com.iCo6.iConomy");
            Method format = wrapper.getMethod("format", double.class);
            Object value = format.invoke(null, money);
            return value == null ? Double.toString(money) : String.valueOf(value);
        } catch (Throwable e) {
            // iConomy can be disabled while LWC keeps the object: /lwc history
            // prints the money name and the charge without asking isActive()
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
            Object account = getAccount(player.getName());

            if (account == null) {
                return 0;
            }

            return balanceOf(getHoldings(account));
        } catch (Throwable e) {
            return 0;
        }
    }

    public boolean canAfford(Player player, double money) {
        if (player == null || !iConomyUsable()) {
            return false;
        }

        try {
            Object account = getAccount(player.getName());

            return account != null && hasEnough(getHoldings(account), money);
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
            Object account = getAccount(serverAccount());

            return account != null && hasEnough(getHoldings(account), money);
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
            Object account = getAccount(player.getName());

            if (account == null) {
                return 0;
            }

            // remove the money from the central bank if applicable
            if (usingCentralBank()) {
                if (!canCentralBankAfford(money)) {
                    return 0;
                }

                Object central = getAccount(serverAccount());

                if (central == null) {
                    return 0;
                }

                subtract(getHoldings(central), money);
            }

            Object holdings = getHoldings(account);
            add(holdings, money);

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

            Object account = getAccount(player.getName());

            if (account == null) {
                return 0;
            }

            Object holdings = getHoldings(account);

            // checked BEFORE the central bank is credited: a refused purchase must
            // not grow the operator's bank balance for free
            if (!hasEnough(holdings, money)) {
                return balanceOf(holdings);
            }

            // add the money to the central bank if applicable
            if (usingCentralBank()) {
                Object central = getAccount(serverAccount());

                if (central == null) {
                    // the transfer cannot be completed: charge nobody rather than
                    // take the money from the player and lose it
                    return balanceOf(holdings);
                }

                add(getHoldings(central), money);
            }

            subtract(holdings, money);

            return balanceOf(holdings);
        } catch (Throwable e) {
            return 0;
        }
    }

}
