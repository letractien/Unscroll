# Bộ nhập môn tiếng Trung phồn thể

Nguồn nội dung hiện tại là hai tài liệu `[PT] 1 Mở đầu.pdf` và `[PT] 1.1 Số từ lượng từ BT.pdf`. Bộ cũ gồm nhiều câu dài và chủ đề ngoài phạm vi hai bài đã được loại khỏi manifest; ứng dụng nạp 72 mục A1 ngắn trong 8 bài, cộng 20 câu dài hơn trong 2 bài (9, 10) và 26 câu phủ phần còn lại của hai PDF trong 3 bài (11-13), cộng 32 câu từ vựng trong 4 nhóm (14-17): tổng 147 câu.

## Lộ trình

1. Phản xạ tức thì: chào, cảm ơn, xin lỗi, tạm biệt.
2. Người và thân phận: học sinh, giáo viên, bác sĩ, y tá, kỹ sư và gia đình.
3. Quốc gia và con người: Việt Nam, Trung Quốc, Đài Loan, Mỹ, Anh; dùng `也` và `都`.
4. Đồ vật và câu hỏi: sách, từ điển, báo, bút; dùng `這`, `那`, `誰`, `哪`, `什麼`.
5. Đếm đồ vật: số 1–10 và các lượng từ đi với người, sách, giấy, động vật, quần áo.
6. Ngày và điện thoại: ngày sinh, ngày tháng, năm, số điện thoại và số lớn.
7. Lượng từ trong đời sống: `位`, `個`, `本`, `張`, `把`, `件`, `條`.
8. Có và không có: `有`, `沒有`, vật nuôi và gia súc.
9. Câu mở rộng: cụm danh từ dài với `的`, số + lượng từ + danh từ, `和`.
10. Câu ghép ý: hai vế với `也`, `可是`, `很`, `不是…是…`.
11. Hỏi lại và đính chính: `您好`, `是不是`, `不是…而是…`, `兩個人`.
12. Số lớn: `零` giữa số, `一十`, cách nói gọn, `兩百`, `千`, `萬`, `億`.
13. Từ bổ sung: `小姐`, `阿`, `知道`, `床`, `路`, `事情`, `第`, `星期`.
14. Xưng hô và người thân (bài 1): `先生`, `太太`, `小姐`, `阿`, `和`, `知道`, `大家`, `弟弟`.
15. Tên người và nơi chốn (bài 1): tên riêng, quốc gia, `筆`, `報紙`, `護士`, lời đáp lễ.
16. Động vật và thiên nhiên (bài 1.1): `雞`, `鴨`, `牛`, `豬`, `羊`, `魚`, `蛇`, `河`, `路`, `床`.
17. Đồ vật, nơi chốn và số lớn (bài 1.1): `河內`, `刀`, `事情`, `十萬`, `億`, `前面`.

## Một lượt học

1. **Phản xạ:** chỉ thấy tình huống/câu dẫn và nghĩa tiếng Việt. Người học phải nghĩ rồi nói trọn câu tiếng Trung trước.
2. **Kiểm tra:** sau khi bấm “đã nói”, bốn lựa chọn mới xuất hiện. Pinyin có thể được ẩn dần khi câu đã nhớ.
3. **Vận dụng:** sau khi trả lời, ứng dụng đưa một yêu cầu đổi người, số, đồ vật hoặc trạng thái để người học tự tạo câu mới.
4. **Khó dần:** khi đã nhớ được 10 câu, các lần ôn sau luân phiên điền từ, nhìn chữ chọn nghĩa, ghép câu, gõ pinyin và nghe; đáp sai được hỏi lại ngay, rồi quay lại theo lịch ôn cách quãng (xem LEARNING_CONTENT.md mục 11).

Quy trình và rule bắt buộc khi thêm bài mới: [CHINESE_CONTENT_RULES.md](CHINESE_CONTENT_RULES.md).

## Quy tắc biên soạn

- Mỗi câu chỉ mang một ý chính, tối đa 18 đơn vị học.
- Từ vựng và tình huống bám hai PDF; chỉ dùng thêm đại từ/hư từ tối thiểu để tạo câu hoàn chỉnh.
- Chữ viết là phồn thể Đài Loan, kèm pinyin có dấu thanh và nghĩa tiếng Việt.
- Khi cách dùng Đài Loan khác tài liệu PDF thì theo Đài Loan: viết `辭典` (PDF viết `詞典`, cùng âm cí diǎn), `沒關係`, `豬`.
- `和` ghi hàn: từ điển Bộ Giáo dục ghi liên từ đọc ㄏㄜˊ (hé, như PDF) và ㄏㄢˋ là âm nói (語音).
- Hỏi số lớn hơn mười dùng `多少`, không dùng `幾`. `件` đếm từng chiếc áo, không phải "bộ".
- Giữ theo PDF dù có cách khác: `姐姐` (cũng viết `姊姊`), `護士` (tên chính thức nay là `護理師`).
- Gợi ý công thức chỉ giữ khung rất ngắn như `S + 是 + N` hoặc `S + 有 + N`.
- Mỗi mục có một nhiệm vụ chuyển đổi để người học không chỉ nhận diện đáp án.

## Cập nhật nội dung

Câu và nghĩa khai báo trong `tools/generate_beginner_curriculum.mjs`; câu dẫn, đáp án sai và cụm cần điền (cụm có nghĩa, không cắt giữa từ) trong `tools/curriculum_questions.mjs` (pinyin của chúng sinh tự động từ `tools/pinyin.mjs`). Đáp án sai không được là một câu đáp hợp lệ cho câu dẫn. Chạy script từ thư mục gốc dự án để sinh lại manifest và các file JSON cho `en-US` và `zh-Hant-TW`. Sau đó chạy `./gradlew :app:testDebugUnitTest` để kiểm tra schema, chữ phồn thể, pinyin, độ dài và luồng bài học.
