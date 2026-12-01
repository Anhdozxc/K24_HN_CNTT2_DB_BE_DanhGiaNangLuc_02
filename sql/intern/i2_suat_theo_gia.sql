-- I2. Suất chiếu giá từ 90.000 đến 110.000 còn ghế (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT m.title, r.name AS room_name, s.start_time, s.price
From showtimes s
join movies m on m.id = s.movie_id
join rooms r on r.id = s.room_id
where s.price between 90000 AND 110000 AND s.available_seats >=1
order by s.price DESC, s.start_time ASC;