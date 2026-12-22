package com.example.yourheatmaps.service

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingBootPolicyTest {
  @Test fun everyPrerequisiteIsRequiredToResumeAfterBoot() {
    for (mask in 0 until 32) {
      val flags = (0 until 5).map { mask and (1 shl it) != 0 }
      assertEquals("Permission/intent combination $mask", mask == 31,
        canResumeTracking(flags[0], flags[1], flags[2], flags[3], flags[4]))
    }
  }
}
