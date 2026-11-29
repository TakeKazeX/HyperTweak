package com.takekazex.hypertweak.util.device

import org.junit.Assert.*
import org.junit.Test

class HardwareIdentityReaderTest {
    private fun response(body: String) = "schema\t1\n$body\ncomplete\t1\n"

    @Test fun `device evidence decodes big endian manufacturer and active components`() {
        val raw = HardwareIdentityReader.parse(response("""
            panel	panel_name=mdss_dsi_p11u_42_0d_0a_dsc_cmd
            dram_vendor	00000006
            dram_type	00000008
            dram_mr6	00000009
            dram_mr7	00000000
            dram_mr8	0000001a
            flash_vendor	SAMSUNG${"  "}
            flash_model	KLUFG8RHKF-F0H1
            flash_life_a	0x01
            flash_life_b	0x01
            flash_eol	0x01
            touch	Driver Ver:Focaltech V3.4 20250717 IC ID:0x3683 BUS:SPI
            fp_vendor	goodix_us2
            fp_module	QTech
        """.trimIndent()))
        val values = HardwareIdentityReader.format(raw)
        assertEquals("SK hynix · ID 0x06", values["dram_vendor"])
        assertEquals("0x00000008", values["dram_type"])
        assertEquals("SAMSUNG", values["flash_vendor"])
        assertEquals("KLUFG8RHKF-F0H1", values["flash_model"])
        assertEquals("FocalTech", values["touch_vendor"])
        assertEquals("FT3683", values["touch_model"])
        assertEquals("Goodix · goodix_us2", values["fp_vendor"])
        assertEquals("QTech", values["fp_module"])
        assertEquals("LIFE_A=0x01 / LIFE_B=0x01 / EOL=0x01", values["flash_life"])
    }

    @Test fun `unfinished oversized malformed and conflicting responses are rejected`() {
        assertTrue(HardwareIdentityReader.parse("schema\t1\ndram_vendor\t00000006").isEmpty())
        assertTrue(HardwareIdentityReader.parse(response("x".repeat(16_384))).isEmpty())
        assertTrue(HardwareIdentityReader.parse(response("dram_vendor\t00000006\ndram_vendor\t00000001")).isEmpty())
        assertTrue(HardwareIdentityReader.parse(response("fp_module\tunknown\nfp_vendor\tnull")).isEmpty())
        assertTrue(HardwareIdentityReader.parse(response("serial_number\tSECRET")).isEmpty())
    }

    @Test fun `unknown IDs retain raw identity and cannot become a guessed supplier`() {
        val values = HardwareIdentityReader.format(mapOf("dram_vendor" to "00000042", "dram_type" to "8"))
        assertEquals("ID 0x42", values["dram_vendor"])
        assertNull(values["dram_type"])
        assertNull(HardwareIdentityReader.panelVendor("boeing_panel"))
        assertNull(HardwareIdentityReader.panelVendor("mdss_dsi_unknown_42_0d_0a_dsc_cmd"))
        assertNull(HardwareIdentityReader.panelVendor("mdss_dsi_p11u_42_0d_0a_dsc_cmd_other"))
        assertNull(HardwareIdentityReader.format(mapOf("dram_vendor" to "06000000"))["dram_vendor"]?.takeIf { it.contains("hynix") })
    }

    @Test fun `panel model matching is confined to the evidenced hardware family`() {
        assertEquals("TCL CSOT (P11U)", HardwareIdentityReader.panelVendor("mdss_dsi_p11u_42_0d_0a_dsc_cmd"))
        assertEquals("BOE", HardwareIdentityReader.panelVendor("mdss_dsi_boe_panel"))
        assertEquals("TCL CSOT", HardwareIdentityReader.panelVendor("mdss_dsi_csot_panel"))
    }

    @Test fun `chip model is decoded only for its explicit active vendor`() {
        assertNull(HardwareIdentityReader.format(mapOf("touch" to "IC ID:0x3683"))["touch_vendor"])
        assertEquals("Synaptics", HardwareIdentityReader.format(mapOf("touch" to "N: Name=\"synaptics_ts\""))["touch_vendor"])
        assertEquals("other_vendor", HardwareIdentityReader.format(mapOf("fp_vendor" to "other_vendor"))["fp_vendor"])
    }

    @Test fun `root clock zram and soc nodes format as raw units`() {
        val values = HardwareIdentityReader.format(HardwareIdentityReader.parse(response("""
            gpu_max	1100
            gpu_min	160
            gpu_cur	1100000000
            gpu_table	1200 1100 160${" "}
            ddr_max	5333000
            ddr_table	547000 5333000 1353000
            zram_algo	lzo [lzo-rle] lz4 zstd
            soc_machine	CANOE
            soc_sku	CANOE-2-AC
            soc_revision	2.0
        """.trimIndent())))
        assertEquals("160–1100 MHz", values["gpu_range"])
        assertEquals("1100 MHz", values["gpu_cur"])
        assertEquals("160 / 1100 / 1200 MHz", values["gpu_table"])
        assertEquals("5333 MHz", values["ddr_max"])
        assertEquals("547 / 1353 / 5333 MHz", values["ddr_table"])
        assertEquals("lzo-rle", values["zram_algo"])
        assertEquals("CANOE", values["soc_machine"])
        assertEquals("CANOE-2-AC", values["soc_sku"])
        assertEquals("2.0", values["soc_revision"])
        assertNull(HardwareIdentityReader.format(mapOf("gpu_table" to "1200 x 160"))["gpu_table"])
    }

    @Test fun `identifiers keep their exact shape and malformed ones are dropped`() {
        val values = HardwareIdentityReader.format(HardwareIdentityReader.parse(response("""
            serial	1a2b3c4d
            cpuid	0x00000123456789ab
            chip_serial	1234567890
            imei1	490154203237518
            imei2	49015420
            wifi_mac	02:11:22:33:44:55
            wifi_factory_mac	00:1a:2b:3c:4d:5e
            bt_mac	00:1a:2b:3c:4d
        """.trimIndent())))
        assertEquals("1a2b3c4d", values["serial"])
        assertEquals("0x00000123456789ab", values["cpuid"])
        assertEquals("1234567890", values["chip_serial"])
        assertEquals("490154203237518", values["imei1"])
        assertNull(values["imei2"])
        assertEquals("02:11:22:33:44:55", values["wifi_mac"])
        assertEquals("00:1A:2B:3C:4D:5E", values["wifi_factory_mac"])
        assertNull(values["bt_mac"])
    }
}
