package meow.ancient.event.events

import meow.ancient.event.types.EventCancellable
import net.minecraft.network.Connection
import net.minecraft.network.protocol.Packet

class PacketSendEvent(
    val packet: Packet<*>,
    val connection: Connection
) : EventCancellable()
