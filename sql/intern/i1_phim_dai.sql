-- I1. Phim chính kịch, hài dài từ 100 phút (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
Select title, genre, duration_min
From movies
where genre in ('Drama', 'Comedy') and duration_min >= 100;
order BY duration_min DESC, title ASC;