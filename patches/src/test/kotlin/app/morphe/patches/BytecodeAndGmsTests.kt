package app.morphe.patches

import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patches.googlephotos.misc.gms.findDeadLowRegistersAt
import app.morphe.patches.shared.misc.hex.Replacement
import app.morphe.util.injectHideViewCall
import app.morphe.util.removeFlags
import app.morphe.util.returnEarly
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.immutable.ImmutableExceptionHandler
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.ImmutableTryBlock
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11n
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21t
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction23x
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BytecodeAndGmsTests {

    private fun makeMethod(
        returnType: String,
        registerCount: Int,
        insns: List<com.android.tools.smali.dexlib2.iface.instruction.Instruction>,
        tryBlocks: List<ImmutableTryBlock> = emptyList(),
    ) = ImmutableMethod(
        "LTest;",
        "target",
        listOf(ImmutableMethodParameter("I", null, null)),
        returnType,
        AccessFlags.PUBLIC.value,
        null,
        null,
        ImmutableMethodImplementation(registerCount, insns, tryBlocks, null),
    ).toMutable()

    @Test
    fun `HexPatch Replacement rejects oversized replacement and pads shorter bytes`() {
        assertThrows(IllegalArgumentException::class.java) {
            Replacement(byteArrayOf(1, 2), byteArrayOf(1, 2, 3), "lib/arm64-v8a/libx.so")
        }
        val valid = Replacement(byteArrayOf(10, 20, 30, 40), byteArrayOf(99, 100), "lib/arm64-v8a/libx.so")
        assertArrayEquals(byteArrayOf(99, 100, 0, 0), valid.replacementBytesPadded)
    }

    @Test
    fun `injectHideViewCall uses invoke-static range for registers 16 and above`() {
        val method = makeMethod(
            "V",
            20,
            listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)),
        )
        method.injectHideViewCall(0, 18, "LHelper;", "hide")
        assertEquals(Opcode.INVOKE_STATIC_RANGE, method.instructions.first().opcode)

        val lowMethod = makeMethod(
            "V",
            8,
            listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)),
        )
        lowMethod.injectHideViewCall(0, 5, "LHelper;", "hide")
        assertEquals(Opcode.INVOKE_STATIC, lowMethod.instructions.first().opcode)
    }

    @Test
    fun `returnEarly enforces return types and escapes string literals`() {
        val voidNull = makeMethod("[I", 2, listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)))
        voidNull.returnEarly(null as Void?)
        assertEquals(Opcode.RETURN_OBJECT, voidNull.instructions[1].opcode)

        val intRejectsNull = makeMethod("I", 2, listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)))
        assertThrows(IllegalStateException::class.java) {
            intRejectsNull.returnEarly(null as Void?)
        }

        val dblMethod = makeMethod("D", 4, listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)))
        dblMethod.returnEarly(3.5)
        assertEquals(Opcode.RETURN_WIDE, dblMethod.instructions[1].opcode)

        val strMethod = makeMethod("Ljava/lang/String;", 2, listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)))
        strMethod.returnEarly("a\"b\\c\nd")
        assertEquals(Opcode.CONST_STRING, strMethod.instructions[0].opcode)
        assertEquals(Opcode.RETURN_OBJECT, strMethod.instructions[1].opcode)
    }

    @Test
    fun `MutableField removeFlags strips multiple flags via bitwise OR`() {
        val field = ImmutableField(
            "LTest;",
            "f",
            "I",
            AccessFlags.PRIVATE.value or AccessFlags.FINAL.value or AccessFlags.STATIC.value,
            null,
            null,
            null,
        ).toMutable()

        field.removeFlags(AccessFlags.PRIVATE, AccessFlags.FINAL)
        assertFalse(AccessFlags.PRIVATE.isSet(field.accessFlags))
        assertFalse(AccessFlags.FINAL.isSet(field.accessFlags))
        assertTrue(AccessFlags.STATIC.isSet(field.accessFlags))
    }

    @Test
    fun `findDeadLowRegistersAt respects branches catch handlers and wide pairs`() {
        // Code layout (pc offsets):
        // 0 (pc=0): nop                   [1 cu]
        // 1 (pc=1): if-eqz v0, +4 (->pc=5)[2 cu] -> reads v0
        // 2 (pc=3): const/4 v1, 0         [1 cu] -> overwrites v1 (def v1)
        // 3 (pc=4): return v1             [1 cu] -> reads v1
        // 4 (pc=5): add-long v2, v2, v4   [2 cu] -> catch block target reads v2,v3 & v4,v5!
        // 5 (pc=7): return v2             [1 cu]
        val insns = listOf(
            ImmutableInstruction10x(Opcode.NOP),
            ImmutableInstruction21t(Opcode.IF_EQZ, 0, 4), // 2 codeUnits -> pc=1 + 4 = pc=5 (idx 4)
            ImmutableInstruction11n(Opcode.CONST_4, 1, 0),
            ImmutableInstruction11x(Opcode.RETURN, 1),
            ImmutableInstruction23x(Opcode.ADD_LONG, 2, 2, 4),
            ImmutableInstruction11x(Opcode.RETURN, 2),
        )
        val tryBlock = ImmutableTryBlock(1, 4, listOf(ImmutableExceptionHandler("Ljava/lang/Throwable;", 5)))
        val impl = ImmutableMethodImplementation(18, insns, listOf(tryBlock), null)

        val deadAtIf = findDeadLowRegistersAt(impl, 1)
        assertFalse("v0 read by if-eqz must be live", 0 in deadAtIf)
        assertTrue("v1 is redefined before use so must be dead at startIndex=1", 1 in deadAtIf)
        assertFalse("v2 read on branch/catch path must be live", 2 in deadAtIf)
        assertFalse("v3 is upper half of wide v2 and must be live", 3 in deadAtIf)
        assertFalse("v4 read by add-long must be live", 4 in deadAtIf)
        assertFalse("v5 is upper half of wide v4 and must be live", 5 in deadAtIf)
        assertTrue("unused low register v6 must be dead", 6 in deadAtIf)
        assertTrue("high registers >= 16 must never be returned", deadAtIf.all { it in 0..15 })
    }
}
