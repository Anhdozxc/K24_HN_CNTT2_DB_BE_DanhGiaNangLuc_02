-- F2. Doanh thu theo phòng chiếu (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
select r.name as room_name,
count(distinct s.id) as so suat
from rooms r
