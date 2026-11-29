package com.library.server;

import com.library.common.model.BorrowRecord;
import com.library.common.model.BorrowStatus;
import com.library.common.model.ReservationRecord;
import com.library.common.model.ReservationStatus;
import com.library.server.net.LibraryServer;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SchedulerTest {
    @TempDir
    Path tempDir;

    @Test
    void overdueCheckAndReservationExpiryRunWithoutThrowing() throws Exception {
        DataStorage storage = new DataStorage(tempDir);
        LibraryService service = new LibraryService(storage);
        LibraryServer server = new LibraryServer(NetworkTestSupport.freeTcpPort(), service,
                NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
        server.start();
        try {
            List<BorrowRecord> borrows = storage.loadBorrows();
            borrows.add(new BorrowRecord(9001L, "BK01-C01", 1, "Lập trình mạng máy tính", "sv001",
                    LocalDate.now().minusDays(10), LocalDate.now().minusDays(1), null, BorrowStatus.BORROWING, 0));
            storage.saveBorrows(borrows);

            server.runCheckOverdue();
            assertEquals(BorrowStatus.OVERDUE, storage.loadBorrows().stream()
                    .filter(b -> b.getId() == 9001L).findFirst().orElseThrow().getStatus());

            List<ReservationRecord> reservations = storage.loadReservations();
            reservations.add(new ReservationRecord(9002L, 2, "Cấu trúc dữ liệu", "sv002",
                    LocalDateTime.now().minusHours(49), LocalDateTime.now().minusHours(1),
                    ReservationStatus.PENDING, "BK02-C01"));
            storage.saveReservations(reservations);

            server.runExpireReservations();
            ReservationRecord expired = storage.loadReservations().stream()
                    .filter(r -> r.getId() == 9002L).findFirst().orElseThrow();
            assertEquals(ReservationStatus.EXPIRED, expired.getStatus());
            assertNull(expired.getAssignedCopyId());

            long untilMidnight = LibraryServer.millisUntilNextMidnight();
            assertTrue(untilMidnight > 0 && untilMidnight <= 86_400_000L);
        } finally {
            server.stop();
        }
    }
}
