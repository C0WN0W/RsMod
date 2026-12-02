package com.cownow.rsmod;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.junit.Test;

public class NativePatchMathTest {

    private static byte[] bytes(String field) throws Exception {
        Field f = NativePatcher.class.getDeclaredField(field);
        f.setAccessible(true);
        return (byte[]) f.get(null);
    }

    private static long leU32(byte[] b) {
        return ((b[3] & 0xFFL) << 24) | ((b[2] & 0xFFL) << 16) | ((b[1] & 0xFFL) << 8) | (b[0] & 0xFFL);
    }

    @Test
    public void retIsRetInstruction() throws Exception {
        assertEquals(0xD65F03C0L, leU32(bytes("RET_BYTES")));
    }

    @Test
    public void trueBodyIsMovW0OneThenRet() throws Exception {
        byte[] b = bytes("TRUE_BYTES");
        assertEquals(8, b.length);
        assertEquals(0x52800020L, leU32(new byte[]{b[0], b[1], b[2], b[3]})); // mov w0,#1
        assertEquals(0xD65F03C0L, leU32(new byte[]{b[4], b[5], b[6], b[7]})); // ret
    }

    @Test
    public void bigBodyIsMovzW0_9999ThenRet() throws Exception {
        byte[] b = bytes("BIG_BYTES");
        long movz = leU32(new byte[]{b[0], b[1], b[2], b[3]});
        assertEquals(0x5284E1E0L, movz);
        assertEquals(9999L, (movz >> 5) & 0xFFFFL); // imm16 == 9999
        assertEquals(0xD65F03C0L, leU32(new byte[]{b[4], b[5], b[6], b[7]}));
    }

    /** 目标表结构：13 项、顺序固定、RVA 落在脚本的合理区间。 */
    @Test
    public void targetTableStructure() {
        String[] expectedNames = {
                "PropsShield::TakeShield",
                "PropUtil::Set_Shield",
                "PropUtil::Set_Levitate",
                "PropFloating::ResetFloating",
                "PropFloating::OnTriggerExit",
                "PropsShield::resetShield",
                "PropsShield::get_IsUseingShield",
                "PropsShield::get_IsTrigger",
                "PropUtil::get_Get_Shield",
                "PropLevitate::get_IsUseingLevitate",
                "PropLevitate::get_IsTrigger",
                "PropLevitate::TakeLevitate",
                "PropUtil::get_Get_Levitate"
        };
        assertArrayEquals(expectedNames, NativePatcher.TARGET_NAMES);
        assertEquals(expectedNames.length, NativePatcher.DEFAULT_RVAS.length);

        for (int i = 0; i < NativePatcher.DEFAULT_RVAS.length; i++) {
            int rva = NativePatcher.DEFAULT_RVAS[i];
            assertTrue("rva#" + i + "=0x" + Integer.toHexString(rva) + " 越界",
                    rva > 0x1000 && rva < 0x2a00000);
        }
        assertEquals(NativePatcher.DEFAULT_RVAS.length, Config.DEFAULT_MASK.length());
    }

    @Test
    public void maskMatchesScriptEnabled() {
        boolean[] mask = Config.maskToArray(Config.DEFAULT_MASK);
        assertTrue(mask[0]);
        assertFalse(mask[1]);   // Set_Shield 默认关
        assertFalse(mask[2]);   // Set_Levitate 默认关
        assertTrue(mask[3]);
        assertTrue(mask[8]);
        for (int i = 9; i < mask.length; i++) {
            assertTrue("新增目标 #" + i + " 默认应开启", mask[i]);
        }
    }

    /** 旧版 9 位掩码升级：原有位保留，新目标补 1。 */
    @Test
    public void shortMaskGetsUpgraded() {
        assertEquals("1001111111111", Config.normalizeMask("100111111"));
        assertEquals("0000000001111", Config.normalizeMask("000000000"));
        assertEquals("1001111111111", Config.normalizeMask("1001111111111"));
        assertEquals("1001111111111", Config.normalizeMask("10011111111111111")); // 超长截断
        assertEquals(Config.DEFAULT_MASK, Config.normalizeMask("10x111111"));
        assertEquals(Config.DEFAULT_MASK, Config.normalizeMask(""));
    }

    /** 探针必须用目标表最后一项，rva.txt 更新后自动跟随。 */
    @Test
    public void probeFollowsLastTarget() throws Exception {
        Method m = NativePatcher.class.getDeclaredMethod("probeRva", int[].class);
        m.setAccessible(true);
        int[] custom = {0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88, 0x99,
                0xaa, 0xbb, 0xcc, 0x99aabb};
        assertEquals(0x99aabb, m.invoke(null, custom));
        assertEquals(NativePatcher.DEFAULT_RVAS[NativePatcher.DEFAULT_RVAS.length - 1],
                m.invoke(null, NativePatcher.DEFAULT_RVAS));
    }

    /** 浮空那 4 项必须挑对补丁体，护盾那套保持不变。 */
    @Test
    public void patchBodySelection() throws Exception {
        Method patchFor = NativePatcher.class.getDeclaredMethod("patchFor", int.class);
        patchFor.setAccessible(true);

        byte[] ret = bytes("RET_BYTES");
        byte[] tru = bytes("TRUE_BYTES");
        byte[] big = bytes("BIG_BYTES");

        assertArrayEquals(tru, (byte[]) patchFor.invoke(null, 9));   // get_IsUseingLevitate
        assertArrayEquals(tru, (byte[]) patchFor.invoke(null, 10));  // get_IsTrigger
        assertArrayEquals(ret, (byte[]) patchFor.invoke(null, 11));  // TakeLevitate
        assertArrayEquals(big, (byte[]) patchFor.invoke(null, 12));  // get_Get_Levitate

        assertArrayEquals(ret, (byte[]) patchFor.invoke(null, 0));   // TakeShield
        assertArrayEquals(tru, (byte[]) patchFor.invoke(null, 6));   // get_IsUseingShield
        assertArrayEquals(tru, (byte[]) patchFor.invoke(null, 7));   // get_IsTrigger
        assertArrayEquals(big, (byte[]) patchFor.invoke(null, 8));   // get_Get_Shield
    }

    /** 默认 RVA 转成 csv 再解析回来必须一致（rva.txt / 设置页都走这条路）。 */
    @Test
    public void rvaCsvRoundTrip() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < NativePatcher.DEFAULT_RVAS.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append("0x").append(Integer.toHexString(NativePatcher.DEFAULT_RVAS[i]));
        }
        int[] parsed = Config.parseRvaList(sb.toString());
        assertNotNull(parsed);
        assertArrayEquals(NativePatcher.DEFAULT_RVAS, parsed);

        // 项数不足 / 非十六进制 -> 判为无效
        assertEquals(null, Config.parseRvaList("0x1,0x2"));
        assertEquals(null, Config.parseRvaList("zz,1,2,3,4,5,6,7,8,9,10,11,12"));
    }
}
