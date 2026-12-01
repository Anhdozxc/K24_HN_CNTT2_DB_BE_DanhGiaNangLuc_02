package vn.rikkei.cinemabox.booking;

import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.payment.PaymentGateway;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

/**
 * Thực thi các thao tác đặt/huỷ vé bên trong transaction thật (tách riêng để đi qua Spring AOP proxy).
 */
@Service
public class BookingTransactionService {

    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final ShowtimeRepository showtimeRepository;
    private final PaymentGateway paymentGateway;

    public BookingTransactionService(BookingRepository bookingRepository,
                                     CustomerRepository customerRepository,
                                     ShowtimeRepository showtimeRepository,
                                     PaymentGateway paymentGateway) {
        this.bookingRepository = bookingRepository;
        this.customerRepository = customerRepository;
        this.showtimeRepository = showtimeRepository;
        this.paymentGateway = paymentGateway;
    }

    @Transactional(rollbackFor = Exception.class)
    public BookingResponse createBookingInTx(CreateBookingRequest request) {
        Showtime showtime = showtimeRepository.findByIdForUpdate(request.showtimeId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy suất chiếu id=" + request.showtimeId()));
        Customer customer = customerRepository.findById(request.customerId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy khách hàng id=" + request.customerId()));

        int quantity = request.quantity();
        if (showtime.getAvailableSeats() < quantity) {
            throw new NotEnoughSeatsException(
                    "Không đủ ghế trống: còn " + showtime.getAvailableSeats() + ", yêu cầu " + quantity);
        }

        long baseAmount = showtime.getPrice() * quantity;
        long totalAmount = "GOLD".equals(customer.getMemberLevel())
                ? baseAmount * 85 / 100
                : baseAmount;

        showtime.setAvailableSeats(showtime.getAvailableSeats() - quantity);
        showtimeRepository.saveAndFlush(showtime);

        String paymentRef = paymentGateway.charge(customer.getId(), totalAmount);

        Booking booking = new Booking();
        booking.setCustomer(customer);
        booking.setShowtime(showtime);
        booking.setQuantity(quantity);
        booking.setTotalAmount(totalAmount);
        booking.setStatus("CONFIRMED");
        booking.setPaymentRef(paymentRef);
        booking.setCreatedAt(LocalDateTime.now());

        Booking saved = bookingRepository.save(booking);
        return BookingResponse.from(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public BookingResponse cancelBookingInTx(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + bookingId));

        Showtime showtime = showtimeRepository.findByIdForUpdate(booking.getShowtime().getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy suất chiếu id=" + booking.getShowtime().getId()));

        if (!"CONFIRMED".equals(booking.getStatus())) {
            throw new InvalidStateException("Chỉ có thể huỷ vé ở trạng thái CONFIRMED");
        }

        booking.setStatus("CANCELLED");
        showtime.setAvailableSeats(showtime.getAvailableSeats() + booking.getQuantity());
        showtimeRepository.save(showtime);

        Booking saved = bookingRepository.save(booking);
        return BookingResponse.from(saved);
    }
}
