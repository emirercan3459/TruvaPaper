package net.truva.truvapaper.network;

/** Base class of packets that go to many players and look the same for all of them. Keeps the bytes of the first encoding. */
public abstract class ReusablePacket {

    volatile byte[] encoded;
}
