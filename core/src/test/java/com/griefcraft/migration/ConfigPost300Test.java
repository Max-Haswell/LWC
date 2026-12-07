package com.griefcraft.migration;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * Converting lwc.properties (the pre-3.0 configuration) to the new layout.
 * <p/>
 * Two values of the old file were copied without being understood:
 * <ul>
 *   <li>{@code database=mysql} (an operator who had already moved to MySQL on
 *       an old build) was written back unchanged. The adapter is resolved with
 *       {@code Type.matchType()}, which only knows "mysql"/"sqlite"; anything
 *       else left LWC without a usable database;</li>
 *   <li>{@code worldguard-allowed-regions} is a hand written, comma separated
 *       list. Region names are compared exactly, so " spawn" (with the space
 *       after the comma) matches no region at all.</li>
 * </ul>
 */
public class ConfigPost300Test {

    @Test
    public void adapterNamesAreNormalised() {
        assertEquals("mysql", ConfigPost300.mysqlAdapter("mysql"));
        assertEquals("mysql", ConfigPost300.mysqlAdapter("MySQL"));
        assertEquals("mysql", ConfigPost300.mysqlAdapter(" mysql "));
        assertEquals("mysql", ConfigPost300.mysqlAdapter("mariadb"));

        // the old builds named the versions explicitly
        assertEquals("mysql", ConfigPost300.mysqlAdapter("mysql-5"));

        assertEquals("sqlite", ConfigPost300.mysqlAdapter("sqlite"));
        assertEquals("sqlite", ConfigPost300.mysqlAdapter("SQLite"));
    }

    @Test
    public void unknownAdapterIsLeftToTheGenericCopy() {
        assertNull(ConfigPost300.mysqlAdapter(""));
        assertNull(ConfigPost300.mysqlAdapter(null));

        // not an adapter name: the generic value copy has to handle it
        assertNull(ConfigPost300.mysqlAdapter("5000"));
    }

    @Test
    public void regionListIsTrimmed() {
        List<String> regions = ConfigPost300.splitRegions("spawn, shops ,market");

        assertEquals(Arrays.asList("spawn", "shops", "market"), regions);
    }

    @Test
    public void emptyRegionEntriesAreDropped() {
        // "a,,b" used to produce a region whose name is the empty string
        assertEquals(Arrays.asList("a", "b"), ConfigPost300.splitRegions("a,,b"));
        assertEquals(Arrays.asList("a"), ConfigPost300.splitRegions(" a , "));
        assertEquals(0, ConfigPost300.splitRegions("").size());
        assertEquals(0, ConfigPost300.splitRegions(null).size());
    }
}
