package vn.rikkei.cinemabox.booking;
import vn.rikkei.cinemabox.booking.BookingRepository;
public class BookingService {
    private final BookingRepository bookingRepository;

    public BookingService(BookingRepository bookingRepository) {
        this.bookingRepository = bookingRepository;
    }
}
