package vn.rikkei.cinemabox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.rikkei.cinemabox.booking.BookingDetailResponse;
import vn.rikkei.cinemabox.booking.BookingResponse;
import vn.rikkei.cinemabox.common.ApiError;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookingApiTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void xemChiTietVeMoiTrangThaiVa404() throws Exception {
        // Vé CONFIRMED (id=1 trong data.sql)
        ResponseEntity<String> confirmedRes = restTemplate.getForEntity("/api/bookings/1", String.class);
        assertThat(confirmedRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode confirmedJson = objectMapper.readTree(confirmedRes.getBody());
        assertThat(confirmedJson.size()).isEqualTo(7);
        assertThat(confirmedJson.get("id").asLong()).isEqualTo(1L);
        assertThat(confirmedJson.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(confirmedJson.get("startTime").asText())
                .matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}");

        // Vé CANCELLED (id=3 trong data.sql)
        ResponseEntity<BookingDetailResponse> cancelledRes =
                restTemplate.getForEntity("/api/bookings/3", BookingDetailResponse.class);
        assertThat(cancelledRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelledRes.getBody()).isNotNull();
        assertThat(cancelledRes.getBody().status()).isEqualTo("CANCELLED");

        // Không tồn tại -> 404
        ResponseEntity<ApiError> notFoundRes = restTemplate.getForEntity("/api/bookings/999999", ApiError.class);
        assertThat(notFoundRes.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notFoundRes.getBody()).isNotNull();
        assertThat(notFoundRes.getBody().error()).isEqualTo("NOT_FOUND");
    }

    @Test
    void datVeStandardVaGoldGiam15PhanTramLamTronXuong() throws Exception {
        Customer standardCustomer = createCustomer("STANDARD");
        Customer goldCustomer = createCustomer("GOLD");
        Showtime showtime = createShowtime(100_001L, 10);

        ResponseEntity<String> stdRawRes = postRawBooking(standardCustomer.getId(), showtime.getId(), 2);
        assertThat(stdRawRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode stdJson = objectMapper.readTree(stdRawRes.getBody());
        assertThat(stdJson.size()).isEqualTo(8);
        assertThat(stdJson.get("customerId").asLong()).isEqualTo(standardCustomer.getId());
        assertThat(stdJson.get("showtimeId").asLong()).isEqualTo(showtime.getId());
        assertThat(stdJson.get("quantity").asInt()).isEqualTo(2);
        assertThat(stdJson.get("totalAmount").asLong()).isEqualTo(200_002L);
        assertThat(stdJson.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(stdJson.get("paymentRef").asText()).startsWith("PAY-");
        assertThat(stdJson.get("createdAt").asText())
                .matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}");

        ResponseEntity<BookingResponse> goldRes = postBooking(goldCustomer.getId(), showtime.getId(), 1);
        assertThat(goldRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        BookingResponse goldBody = goldRes.getBody();
        assertThat(goldBody).isNotNull();
        // 100_001 * 85 / 100 = 85_000 (làm tròn xuống)
        assertThat(goldBody.totalAmount()).isEqualTo(85_000L);

        Showtime reloaded = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(reloaded.getAvailableSeats()).isEqualTo(7);
    }

    @Test
    void datVeLoiValidation404VaKhongDuGhe() {
        Customer customer = createCustomer("STANDARD");
        Showtime showtime = createShowtime(90_000L, 3);

        ResponseEntity<ApiError> qtyZero = postBookingError(customer.getId(), showtime.getId(), 0);
        assertThat(qtyZero.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(qtyZero.getBody().error()).isEqualTo("VALIDATION_FAILED");
        assertThat(qtyZero.getBody().details()).extracting(ApiError.FieldViolation::field).contains("quantity");

        ResponseEntity<ApiError> qtyNine = postBookingError(customer.getId(), showtime.getId(), 9);
        assertThat(qtyNine.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(qtyNine.getBody().error()).isEqualTo("VALIDATION_FAILED");

        ResponseEntity<ApiError> noCustomer = postBookingError(999_999L, showtime.getId(), 1);
        assertThat(noCustomer.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(noCustomer.getBody().error()).isEqualTo("NOT_FOUND");

        ResponseEntity<ApiError> noShowtime = postBookingError(customer.getId(), 999_999L, 1);
        assertThat(noShowtime.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(noShowtime.getBody().error()).isEqualTo("NOT_FOUND");

        ResponseEntity<ApiError> notEnough = postBookingError(customer.getId(), showtime.getId(), 4);
        assertThat(notEnough.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(notEnough.getBody().error()).isEqualTo("NOT_ENOUGH_SEATS");

        Showtime reloaded = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(reloaded.getAvailableSeats()).isEqualTo(3);
    }

    @Test
    void thanhToanBiTuChoiTra402VaHoanTacGheTrongDb() {
        Customer customer = createCustomer("STANDARD");
        Showtime showtime = createShowtime(250_000L, 10);

        // 250_000 * 5 = 1_250_000 > 1_000_000 -> FakePaymentGateway từ chối
        ResponseEntity<ApiError> res = postBookingError(customer.getId(), showtime.getId(), 5);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().status()).isEqualTo(402);
        assertThat(res.getBody().error()).isEqualTo("PAYMENT_FAILED");

        Showtime reloaded = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(reloaded.getAvailableSeats()).isEqualTo(10);

        Integer bookingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class,
                showtime.getId());
        assertThat(bookingCount).isEqualTo(0);
    }

    @Test
    void huyVeThanhCongTraGheHuyLan2Tra409VaKhongCoTra404() {
        Customer customer = createCustomer("STANDARD");
        Showtime showtime = createShowtime(100_000L, 10);

        ResponseEntity<BookingResponse> created = postBooking(customer.getId(), showtime.getId(), 4);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Long bookingId = created.getBody().id();
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(6);

        ResponseEntity<BookingResponse> cancelled = restTemplate.postForEntity(
                "/api/bookings/" + bookingId + "/cancel", null, BookingResponse.class);
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelled.getBody()).isNotNull();
        assertThat(cancelled.getBody().status()).isEqualTo("CANCELLED");
        assertThat(cancelled.getBody().quantity()).isEqualTo(4);
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(10);

        ResponseEntity<ApiError> secondCancel = restTemplate.postForEntity(
                "/api/bookings/" + bookingId + "/cancel", null, ApiError.class);
        assertThat(secondCancel.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(secondCancel.getBody().error()).isEqualTo("INVALID_STATE");
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(10);

        ResponseEntity<ApiError> missingCancel = restTemplate.postForEntity(
                "/api/bookings/999999/cancel", null, ApiError.class);
        assertThat(missingCancel.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missingCancel.getBody().error()).isEqualTo("NOT_FOUND");
    }

    @Test
    void jsonHongHoacThamSoIdSaiKieuTra400BadRequest() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<ApiError> badJson = restTemplate.postForEntity(
                "/api/bookings", new HttpEntity<>("{bad-json", headers), ApiError.class);
        assertThat(badJson.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(badJson.getBody().error()).isEqualTo("BAD_REQUEST");

        ResponseEntity<ApiError> badPathId = restTemplate.getForEntity("/api/bookings/abc", ApiError.class);
        assertThat(badPathId.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(badPathId.getBody().error()).isEqualTo("BAD_REQUEST");
    }

    @Test
    void huyCungMotVeDongThoiChiThanhCongMotLan() throws Exception {
        Customer customer = createCustomer("STANDARD");
        Showtime showtime = createShowtime(100_000L, 10);
        Long bookingId = postBooking(customer.getId(), showtime.getId(), 3).getBody().id();

        int threadCount = 5;
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return restTemplate.postForEntity("/api/bookings/" + bookingId + "/cancel", null, String.class);
            }));
        }
        ready.await();
        start.countDown();

        int okCount = 0;
        int conflictCount = 0;
        for (Future<ResponseEntity<String>> f : futures) {
            ResponseEntity<String> res = f.get();
            if (res.getStatusCode() == HttpStatus.OK) {
                okCount++;
            } else if (res.getStatusCode() == HttpStatus.CONFLICT) {
                ApiError err = objectMapper.readValue(res.getBody(), ApiError.class);
                assertThat(err.error()).isEqualTo("INVALID_STATE");
                conflictCount++;
            } else {
                throw new AssertionError("Unexpected status: " + res.getStatusCode());
            }
        }
        pool.shutdown();

        assertThat(okCount).isEqualTo(1);
        assertThat(conflictCount).isEqualTo(4);
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(10);
    }

    @Test
    void rangBuocDbTuChanUpdateGheAm() {
        Showtime showtime = createShowtime(100_000L, 5);
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE showtimes SET available_seats = -1 WHERE id = ?", showtime.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void datVeDongThoiCungSuatChieuKhongBanVuotGhe() throws Exception {
        Customer customer = createCustomer("STANDARD");
        Showtime showtime = createShowtime(100_000L, 5);

        int threadCount = 15;
        List<Callable<ResponseEntity<String>>> tasks = new ArrayList<>();
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);

        for (int i = 0; i < threadCount; i++) {
            tasks.add(() -> {
                ready.countDown();
                start.await();
                return postRawBooking(customer.getId(), showtime.getId(), 1);
            });
        }

        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();
        for (Callable<ResponseEntity<String>> task : tasks) {
            futures.add(pool.submit(task));
        }
        ready.await();
        start.countDown();

        int successCount = 0;
        int notEnoughSeatsCount = 0;
        for (Future<ResponseEntity<String>> future : futures) {
            ResponseEntity<String> res = future.get();
            if (res.getStatusCode() == HttpStatus.CREATED) {
                successCount++;
            } else if (res.getStatusCode() == HttpStatus.CONFLICT) {
                ApiError err = objectMapper.readValue(res.getBody(), ApiError.class);
                assertThat(err.error()).isEqualTo("NOT_ENOUGH_SEATS");
                notEnoughSeatsCount++;
            } else {
                throw new AssertionError("Unexpected status: " + res.getStatusCode());
            }
        }
        pool.shutdown();

        assertThat(successCount).isEqualTo(5);
        assertThat(notEnoughSeatsCount).isEqualTo(10);

        Showtime reloaded = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(reloaded.getAvailableSeats()).isEqualTo(0);

        Integer confirmedWithRef = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED' AND payment_ref IS NOT NULL",
                Integer.class,
                showtime.getId());
        assertThat(confirmedWithRef).isEqualTo(5);
    }

    @Test
    void datVeDongThoiHaiSuatChieuKhacNhau() throws Exception {
        Customer customer = createCustomer("STANDARD");
        Showtime showtimeA = createShowtime(100_000L, 4);
        Showtime showtimeB = createShowtime(100_000L, 4);

        int threadsPerShowtime = 6;
        CountDownLatch ready = new CountDownLatch(threadsPerShowtime * 2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threadsPerShowtime * 2);
        List<Future<ResponseEntity<String>>> futuresA = new ArrayList<>();
        List<Future<ResponseEntity<String>>> futuresB = new ArrayList<>();

        for (int i = 0; i < threadsPerShowtime; i++) {
            futuresA.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return postRawBooking(customer.getId(), showtimeA.getId(), 1);
            }));
            futuresB.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return postRawBooking(customer.getId(), showtimeB.getId(), 1);
            }));
        }

        ready.await();
        start.countDown();

        int okA = countCreated(futuresA);
        int okB = countCreated(futuresB);
        pool.shutdown();

        assertThat(okA).isEqualTo(4);
        assertThat(okB).isEqualTo(4);
        assertThat(showtimeRepository.findById(showtimeA.getId()).orElseThrow().getAvailableSeats()).isEqualTo(0);
        assertThat(showtimeRepository.findById(showtimeB.getId()).orElseThrow().getAvailableSeats()).isEqualTo(0);
    }

    @Test
    void datVeDongThoiLanRequestThanhToanLoiGiuDungSoGhe() throws Exception {
        Customer customer = createCustomer("STANDARD");
        int initialSeats = 10;
        // Giá 200_000: quantity=2 -> 400_000 (thành công), quantity=6 -> 1_200_000 (lỗi 402 và rollback)
        Showtime showtime = createShowtime(200_000L, initialSeats);

        int validThreads = 2;
        int failThreads = 4;
        int totalThreads = validThreads + failThreads;
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);

        List<Future<ResponseEntity<String>>> validFutures = new ArrayList<>();
        List<Future<ResponseEntity<String>>> failFutures = new ArrayList<>();

        for (int i = 0; i < validThreads; i++) {
            validFutures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return postRawBooking(customer.getId(), showtime.getId(), 2);
            }));
        }
        for (int i = 0; i < failThreads; i++) {
            failFutures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return postRawBooking(customer.getId(), showtime.getId(), 6);
            }));
        }

        ready.await();
        start.countDown();

        for (Future<ResponseEntity<String>> f : validFutures) {
            assertThat(f.get().getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }
        for (Future<ResponseEntity<String>> f : failFutures) {
            ResponseEntity<String> res = f.get();
            assertThat(res.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
            ApiError err = objectMapper.readValue(res.getBody(), ApiError.class);
            assertThat(err.error()).isEqualTo("PAYMENT_FAILED");
        }
        pool.shutdown();

        int remainingSeats = showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats();
        Integer bookedQty = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class,
                showtime.getId());

        assertThat(remainingSeats).isEqualTo(6);
        assertThat(bookedQty).isEqualTo(4);
        assertThat(initialSeats).isEqualTo(remainingSeats + bookedQty);
    }

    private int countCreated(List<Future<ResponseEntity<String>>> futures) throws Exception {
        int created = 0;
        for (Future<ResponseEntity<String>> f : futures) {
            ResponseEntity<String> res = f.get();
            if (res.getStatusCode() == HttpStatus.CREATED) {
                created++;
            } else {
                assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            }
        }
        return created;
    }

    private Customer createCustomer(String memberLevel) {
        Customer c = new Customer();
        c.setFullName("Test " + memberLevel);
        c.setEmail("booking-" + UUID.randomUUID() + "@example.com");
        c.setMemberLevel(memberLevel);
        c.setCreatedAt(LocalDateTime.now());
        return customerRepository.save(c);
    }

    private Showtime createShowtime(long price, int availableSeats) {
        Showtime s = new Showtime();
        s.setMovie(movieRepository.findById(1L).orElseThrow());
        s.setRoom(roomRepository.findById(1L).orElseThrow());
        s.setStartTime(LocalDateTime.of(2026, 12, 10, 19, 30, 0));
        s.setPrice(price);
        s.setAvailableSeats(availableSeats);
        return showtimeRepository.save(s);
    }

    private ResponseEntity<BookingResponse> postBooking(Long customerId, Long showtimeId, int quantity) {
        return restTemplate.postForEntity(
                "/api/bookings",
                Map.of("customerId", customerId, "showtimeId", showtimeId, "quantity", quantity),
                BookingResponse.class);
    }

    private ResponseEntity<ApiError> postBookingError(Long customerId, Long showtimeId, int quantity) {
        return restTemplate.postForEntity(
                "/api/bookings",
                Map.of("customerId", customerId, "showtimeId", showtimeId, "quantity", quantity),
                ApiError.class);
    }

    private ResponseEntity<String> postRawBooking(Long customerId, Long showtimeId, int quantity) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(
                Map.of("customerId", customerId, "showtimeId", showtimeId, "quantity", quantity),
                headers);
        return restTemplate.postForEntity("/api/bookings", entity, String.class);
    }
}
