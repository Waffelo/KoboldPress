package net.waffelo.koboldpress.bluetooth.pairing

import android.bluetooth.BluetoothDevice
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BondClassifyTest {
    @Test
    fun bondingThenNoneIsRejected() {
        assertEquals(
            BondState.Rejected,
            classifyBond(BluetoothDevice.BOND_BONDING, BluetoothDevice.BOND_NONE),
        )
    }

    @Test
    fun otherTransitions() {
        assertEquals(BondState.Bonded, classifyBond(BluetoothDevice.BOND_BONDING, BluetoothDevice.BOND_BONDED))
        assertEquals(BondState.Bonding, classifyBond(BluetoothDevice.BOND_NONE, BluetoothDevice.BOND_BONDING))
        assertEquals(BondState.None, classifyBond(BluetoothDevice.BOND_NONE, BluetoothDevice.BOND_NONE))
    }
}
