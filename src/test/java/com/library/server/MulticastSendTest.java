package com.library.server;

import com.library.common.net.CommandType;
import com.library.common.net.MulticastMessage;
import com.library.common.net.ResponseStatus;
import com.library.server.net.LibraryServer;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ObjectInputStream;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MulticastSendTest {
    @TempDir
    Path tempDir;

    @Test
    void announceAndRealtimeEventAreSentToMulticastGroup() throws Exception {
        int groupPort = NetworkTestSupport.freeUdpPort();
        InetAddress group = InetAddress.getByName("224.0.0.100");
        try (MulticastSocket receiver = new MulticastSocket(groupPort)) {
            receiver.joinGroup(group);
            receiver.setSoTimeout(4000);

            LibraryService service = new LibraryService(new DataStorage(tempDir));
            LibraryServer server = new LibraryServer(NetworkTestSupport.freeTcpPort(), service,
                    NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", groupPort);
            server.start();
            try (NetworkTestSupport.RawClient librarian = new NetworkTestSupport.RawClient(server.getTcpPort());
                 NetworkTestSupport.RawClient student = new NetworkTestSupport.RawClient(server.getTcpPort())) {
                assertEquals(1, server.getMulticastService().getTimeToLive());
                assertEquals(ResponseStatus.OK, librarian.send(CommandType.LOGIN,
                        Map.of("username", "admin", "password", "admin123")).getStatus());
                assertEquals(ResponseStatus.OK, student.send(CommandType.LOGIN,
                        Map.of("username", "sv001", "password", "123")).getStatus());

                assertEquals(ResponseStatus.OK, librarian.send(CommandType.ANNOUNCE,
                        Map.of("title", "Thông báo thư viện", "content", "Đóng cửa sau 15 phút")).getStatus());
                MulticastMessage announcement = receive(receiver);
                assertEquals("Thông báo thư viện", announcement.getTitle());
                assertEquals("Đóng cửa sau 15 phút", announcement.getContent());

                assertEquals(ResponseStatus.OK, student.send(CommandType.BORROW,
                        Map.of("bookId", 1, "days", 14)).getStatus());
                MulticastMessage eventMessage = receive(receiver);
                assertEquals("BOOKS_CHANGED", eventMessage.getTitle());
            } finally {
                server.stop();
                receiver.leaveGroup(group);
            }
        }
    }

    private static MulticastMessage receive(MulticastSocket socket) throws Exception {
        DatagramPacket packet = new DatagramPacket(new byte[8192], 8192);
        socket.receive(packet);
        try (ObjectInputStream in = new ObjectInputStream(
                new ByteArrayInputStream(packet.getData(), packet.getOffset(), packet.getLength()))) {
            return (MulticastMessage) in.readObject();
        }
    }
}
