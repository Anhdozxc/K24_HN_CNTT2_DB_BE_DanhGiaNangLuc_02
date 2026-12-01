package vn.rikkei.cinemabox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class SqlQueryVerificationTest {

    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUpDatabase() throws Exception {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:sql_verify_db;MODE=MySQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        try (var conn = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(conn, new FileSystemResource("src/main/resources/schema.sql"));
            ScriptUtils.executeSqlScript(conn, new FileSystemResource("src/main/resources/data.sql"));
        }
        jdbcTemplate = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void tearDownDatabase() {
        jdbcTemplate.execute("DROP ALL OBJECTS");
    }

    @Test
    void i1PhimDaiDungCotVaThuTu() throws Exception {
        String sql = readSingleSql("sql/intern/i1_phim_dai.sql");
        List<String> columns = queryColumnNames(sql);
        assertThat(columns).containsExactly("title", "genre", "duration_min");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).get("title")).isEqualTo("Lời Hứa Năm Ấy");
        assertThat(rows.get(0).get("genre")).isEqualTo("DRAMA");
        assertThat(((Number) rows.get(0).get("duration_min")).intValue()).isEqualTo(115);

        assertThat(rows.get(1).get("title")).isEqualTo("Ba Chàng Ngốc Ở Đà Lạt");
        assertThat(rows.get(1).get("genre")).isEqualTo("COMEDY");
        assertThat(((Number) rows.get(1).get("duration_min")).intValue()).isEqualTo(110);

        assertThat(rows.get(2).get("title")).isEqualTo("Nụ Cười Mùa Thu");
        assertThat(rows.get(2).get("genre")).isEqualTo("DRAMA");
        assertThat(((Number) rows.get(2).get("duration_min")).intValue()).isEqualTo(105);
    }

    @Test
    void i2SuatTheoGiaDungCotVaLocGhe() throws Exception {
        String sql = readSingleSql("sql/intern/i2_suat_theo_gia.sql");
        List<String> columns = queryColumnNames(sql);
        assertThat(columns).containsExactly("title", "room_name", "start_time", "price");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).get("title")).isEqualTo("Cuộc Đua Cuối Cùng");
        assertThat(rows.get(0).get("room_name")).isEqualTo("Phòng 1");
        assertThat(((Number) rows.get(0).get("price")).longValue()).isEqualTo(110000L);

        assertThat(rows.get(1).get("title")).isEqualTo("Hành Tinh Cát Đỏ");
        assertThat(((Number) rows.get(1).get("price")).longValue()).isEqualTo(100000L);

        assertThat(rows.get(2).get("title")).isEqualTo("Ngôi Nhà Trong Sương");
        assertThat(((Number) rows.get(2).get("price")).longValue()).isEqualTo(90000L);
    }

    @Test
    void i3VeDaHuyDungCotVaThuTu() throws Exception {
        String sql = readSingleSql("sql/intern/i3_ve_da_huy.sql");
        List<String> columns = queryColumnNames(sql);
        assertThat(columns).containsExactly("booking_id", "full_name", "email", "title", "created_at");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        assertThat(rows).hasSize(2);
        assertThat(((Number) rows.get(0).get("booking_id")).longValue()).isEqualTo(8L);
        assertThat(rows.get(0).get("email")).isEqualTo("dung.pham@example.com");
        assertThat(((Number) rows.get(1).get("booking_id")).longValue()).isEqualTo(3L);
        assertThat(rows.get(1).get("email")).isEqualTo("an.nguyen@example.com");
    }

    @Test
    void f1TaoBangPromotionsVaKiemTraRangBuoc() throws Exception {
        String ddl = readSingleSql("sql/fresher/f1_promotions.sql");
        jdbcTemplate.execute(ddl);

        jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) VALUES (?, ?, ?, ?, ?)",
                "SALE20", 20, 1L, "2026-12-01", "2026-12-31");
        jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) VALUES (?, ?, ?, ?, ?)",
                "ALL50", 50, null, "2026-12-01", "2026-12-01");

        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM promotions", Integer.class);
        assertThat(count).isEqualTo(2);

        // Trùng code
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) VALUES (?, ?, ?, ?, ?)",
                "SALE20", 10, null, "2026-12-01", "2026-12-10"))
                .isInstanceOf(DataAccessException.class);

        // Phần trăm ngoài khoảng 1..50
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) VALUES (?, ?, ?, ?, ?)",
                "ZERO0", 0, null, "2026-12-01", "2026-12-10"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) VALUES (?, ?, ?, ?, ?)",
                "OVER60", 60, null, "2026-12-01", "2026-12-10"))
                .isInstanceOf(DataAccessException.class);

        // valid_to < valid_from
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) VALUES (?, ?, ?, ?, ?)",
                "BADDATE", 15, null, "2026-12-10", "2026-12-01"))
                .isInstanceOf(DataAccessException.class);

        // movie_id không tồn tại
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) VALUES (?, ?, ?, ?, ?)",
                "BADMOVIE", 15, 9999L, "2026-12-01", "2026-12-10"))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void f2DoanhThuTheoPhongGomPhongChuaBanVe() throws Exception {
        jdbcTemplate.update("INSERT INTO rooms (name, total_seats) VALUES ('Phòng Trống', 50)");
        jdbcTemplate.update("INSERT INTO rooms (name, total_seats) VALUES ('Phòng Chỉ Huỷ', 40)");
        Long cancelledRoomId = jdbcTemplate.queryForObject(
                "SELECT id FROM rooms WHERE name = 'Phòng Chỉ Huỷ'", Long.class);
        jdbcTemplate.update(
                "INSERT INTO showtimes (movie_id, room_id, start_time, price, available_seats) VALUES (1, ?, '2026-12-07 18:00:00', 100000, 40)",
                cancelledRoomId);
        Long cancelledShowtimeId = jdbcTemplate.queryForObject(
                "SELECT id FROM showtimes WHERE room_id = ?", Long.class, cancelledRoomId);
        jdbcTemplate.update(
                "INSERT INTO bookings (customer_id, showtime_id, quantity, total_amount, status, payment_ref) VALUES (1, ?, 2, 170000, 'CANCELLED', NULL)",
                cancelledShowtimeId);

        String sql = readSingleSql("sql/fresher/f2_doanh_thu_theo_phong.sql");
        List<String> columns = queryColumnNames(sql);
        assertThat(columns).containsExactly("room_name", "so_suat", "doanh_thu");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        assertThat(rows).hasSize(6);

        Map<String, Object> imax = findRow(rows, "room_name", "Phòng IMAX");
        assertThat(((Number) imax.get("so_suat")).longValue()).isEqualTo(4L);
        assertThat(((Number) imax.get("doanh_thu")).longValue()).isEqualTo(1254000L);

        Map<String, Object> emptyRoom = findRow(rows, "room_name", "Phòng Trống");
        assertThat(((Number) emptyRoom.get("so_suat")).longValue()).isEqualTo(0L);
        assertThat(emptyRoom.get("doanh_thu")).isNotNull();
        assertThat(((Number) emptyRoom.get("doanh_thu")).longValue()).isEqualTo(0L);

        Map<String, Object> cancelledOnlyRoom = findRow(rows, "room_name", "Phòng Chỉ Huỷ");
        assertThat(((Number) cancelledOnlyRoom.get("so_suat")).longValue()).isEqualTo(1L);
        assertThat(cancelledOnlyRoom.get("doanh_thu")).isNotNull();
        assertThat(((Number) cancelledOnlyRoom.get("doanh_thu")).longValue()).isEqualTo(0L);
    }

    @Test
    void f3PhimBanChayDungDieuKienHavingVaThuTu() throws Exception {
        String sql = readSingleSql("sql/fresher/f3_phim_ban_chay.sql");
        List<String> columns = queryColumnNames(sql);
        assertThat(columns).containsExactly("title", "so_luot_dat", "tong_ve");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        assertThat(rows).hasSize(3);

        assertThat(rows.get(0).get("title")).isEqualTo("Biệt Đội Sấm Sét");
        assertThat(((Number) rows.get(0).get("so_luot_dat")).longValue()).isEqualTo(3L);
        assertThat(((Number) rows.get(0).get("tong_ve")).longValue()).isEqualTo(9L);

        assertThat(rows.get(1).get("title")).isEqualTo("Hành Tinh Cát Đỏ");
        assertThat(((Number) rows.get(1).get("so_luot_dat")).longValue()).isEqualTo(2L);
        assertThat(((Number) rows.get(1).get("tong_ve")).longValue()).isEqualTo(8L);

        assertThat(rows.get(2).get("title")).isEqualTo("Nụ Cười Mùa Thu");
        assertThat(((Number) rows.get(2).get("so_luot_dat")).longValue()).isEqualTo(2L);
        assertThat(((Number) rows.get(2).get("tong_ve")).longValue()).isEqualTo(3L);
    }

    private String readSingleSql(String relativePath) throws Exception {
        String content = Files.readString(Path.of(relativePath), StandardCharsets.UTF_8).trim();
        if (content.endsWith(";")) {
            content = content.substring(0, content.length() - 1).trim();
        }
        return content;
    }

    private List<String> queryColumnNames(String sql) {
        return jdbcTemplate.query(sql, rs -> {
            ResultSetMetaData meta = rs.getMetaData();
            List<String> cols = new ArrayList<>();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                cols.add(meta.getColumnLabel(i).toLowerCase());
            }
            return cols;
        });
    }

    private Map<String, Object> findRow(List<Map<String, Object>> rows, String key, String value) {
        return rows.stream()
                .filter(row -> value.equals(row.get(key)))
                .findFirst()
                .orElseThrow();
    }
}
