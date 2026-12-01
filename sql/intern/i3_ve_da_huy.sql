-- I3. Danh sách vé đã huỷ (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
Select b.id as booking_id, c.full_name, c.email, m.title, b.created_at, b.created_at
from bookings b
join customers c ON c.id = b.customer_id
join showtimes s ON s.id = b.showtime_id
join movies m ON m.id = s.movie_id
where b.status = 'cancelled'
order by b.created_at DESC;