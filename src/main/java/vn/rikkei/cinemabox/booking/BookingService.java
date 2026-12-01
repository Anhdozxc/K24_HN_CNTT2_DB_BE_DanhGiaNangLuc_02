package vn.rikkei.cinemabox.booking;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;

@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final BookingTransactionService bookingTransactionService;
    private final ConcurrentHashMap<Long, ReentrantLock> showtimeLocks = new ConcurrentHashMap<>();

    public BookingService(BookingRepository bookingRepository,
                          BookingTransactionService bookingTransactionService) {
        this.bookingRepository = bookingRepository;
        this.bookingTransactionService = bookingTransactionService;
    }

    @Transactional(readOnly = true)
    public BookingDetailResponse getById(Long id) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + id));
        return BookingDetailResponse.from(booking);
    }

    public BookingResponse createBooking(CreateBookingRequest request) {
        ReentrantLock lock = lockFor(request.showtimeId());
        lock.lock();
        try {
            return bookingTransactionService.createBookingInTx(request);
        } finally {
            lock.unlock();
        }
    }

    public BookingResponse cancelBooking(Long id) {
        Long showtimeId = bookingRepository.findShowtimeIdById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + id));
        ReentrantLock lock = lockFor(showtimeId);
        lock.lock();
        try {
            return bookingTransactionService.cancelBookingInTx(id);
        } finally {
            lock.unlock();
        }
    }

    private ReentrantLock lockFor(Long showtimeId) {
        return showtimeLocks.computeIfAbsent(showtimeId, id -> new ReentrantLock());
    }
}
