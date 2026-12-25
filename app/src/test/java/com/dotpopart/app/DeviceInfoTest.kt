package com.dotpopart.app

import com.dotpopart.app.device.DeviceInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceInfoTest {
    /** 別の機種のバックアップから戻されたキャッシュは使わない（docs/review.md の R2-1）。 */
    @Test
    fun cacheIsOnlyForTheSameModel() {
        assertTrue(DeviceInfo.cacheUsable(13, "A069P", "A069P"))
        assertTrue(DeviceInfo.cacheUsable(25, "A024", "A024"))
        assertFalse(DeviceInfo.cacheUsable(25, "A024", "A069P"))
        assertFalse(DeviceInfo.cacheUsable(13, null, "A069P")) // 機種を記録していなかった前の版のキャッシュ
        assertFalse(DeviceInfo.cacheUsable(0, "A069P", "A069P"))
    }
}
