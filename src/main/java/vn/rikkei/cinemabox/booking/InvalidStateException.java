package vn.rikkei.cinemabox.booking;

/** Ném ra khi thao tác không hợp lệ với trạng thái hiện tại của vé (409 INVALID_STATE). */
public class InvalidStateException extends RuntimeException {

    public InvalidStateException(String message) {
        super(message);
    }
}
