package vn.rikkei.cinemabox.common;

/** Ném ra khi dữ liệu bị xung đột, ví dụ trùng email (409 CONFLICT). */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
