# Bộ nhập môn tiếng Trung phồn thể

Các nhóm câu bám theo năm PDF. Bài 2 có nhiều mẫu số cần luyện, gồm cách đọc năm và số điện thoại, số có 零, cách nói gọn, số lớn và lượng từ theo danh từ.

| Bài | PDF và chủ điểm | Câu | Nhóm | Mục từ trong PDF |
| --- | --- | ---: | ---: | ---: |
| 1 | 1 Mở đầu · Câu thể từ vị ngữ | 57 | 7 | 49 |
| 2 | 1.1 Số từ lượng từ BT · Số từ và lượng từ | 70 | 7 | 63 |
| 3 | Bài 2 BT · Câu tính từ | 45 | 5 | 79 |
| 4 | Bài 3 BT · Câu động từ | 45 | 5 | 119 |
| 5 | Bài 3.1 BT · Hỏi số lượng, ngày giờ, tuổi và giá | 45 | 5 | 142 |
| **Tổng** | | **262** | **29** | **452** |

Bài 2 gộp việc luyện sở hữu và vật nuôi vào các nhóm có cùng chủ điểm. Bài 3 thêm tình huống thử đồ. Bài 4 thêm tặng quà, gọi điện và sinh hoạt. Bài 5 thêm hẹn gặp, nói khoảng thời gian và mua hàng. Mỗi bài phải có 35–70 câu và 4–7 nhóm. Mỗi nhóm có 8–10 câu.

## Một lượt học

- Thẻ từ xen kẽ với câu ngay từ buổi đầu. Khi giới thiệu từ trong mỗi bài, app đi theo thứ tự từ cốt lõi, từ thứ cấp, rồi các từ còn lại. App chuyển tiếp sau khi thẻ đã xuất hiện. Mỗi từ có thẻ nhận mặt chữ rồi đến thẻ gõ pinyin sau một lần trả lời đúng.
- Sau khi khử trùng lặp và thêm năm mục nền tảng ở Bài 1, có 397 từ với 794 thẻ. Giới hạn theo ngày tính từ và câu mới. Thẻ ôn và bài gõ pinyin của từ đã gặp vẫn tiếp tục sau khi đạt giới hạn.
- Từ, thẻ pinyin và câu mới cùng đi theo bài đang học. Bài tiếp theo mở khi tất cả thẻ của bài hiện tại đã xuất hiện. Thẻ đến hạn ở bài đã mở vẫn có thể xuất hiện để ôn.
- Khi chọn câu tiếng Hoa, người học dựa vào nghĩa tiếng Việt và câu dẫn. Cả bốn lựa chọn đều là câu có thể dùng được. Khi gõ chữ, gợi ý yêu cầu cách diễn đạt đã học và hiện câu mẫu sau khi kiểm tra.
- Một câu được xác nhận sau lần trả lời đúng thứ hai, ở lần ôn đến hạn ít nhất một ngày sau lần đúng đầu. Sau đó app luân phiên gõ chữ phồn thể, gõ cụm bị khuyết, xếp chữ, gõ pinyin, đọc hiểu và nghe. Khi trả lời sai, câu quay về dạng dễ.
- Pinyin nhận dấu thanh hoặc số thanh. Thanh nhẹ chấp nhận số 0, số 5 hoặc dạng không dấu. Liên từ 和 hiển thị hàn và chấp nhận cả hé.
- Âm thanh tổng hợp giọng Đài Loan của nội dung mẫu phát ngoại tuyến. Bài nghe có lựa chọn chuyển sang đọc hiểu.

## Biên soạn

Câu, bản dịch và nhiệm vụ vận dụng nằm trong `tools/generate_beginner_curriculum.mjs`. Câu dẫn và cụm điền nằm trong `tools/curriculum_questions.mjs`. Pinyin sinh từ `tools/pinyin.mjs`. Tiến độ lưu theo ID câu. Câu đã bỏ có ID để trống hoặc nhóm đã dừng dùng, và ID đó không được cấp cho câu khác.

Trong `tools/lessons/bai_NN.json`, `wordPriority.core` và `wordPriority.secondary` ghi thứ tự giới thiệu từ. Bài 1 có thêm 我, 你, 他, 她 và 不是 trong `supplementalVocabulary`. Script giữ thứ tự nguồn để gán ID, rồi sắp xếp các thẻ đã có ID theo thứ tự học.

Lượt rà soát áp dụng cách dùng tiếng Hoa ở Đài Loan, chẳng hạn 公車, 週末, 冷氣 và 有點. Một số từ trong bảng 生詞 chỉ học bằng thẻ và được ghi trong `cardOnlyVocabulary`. Xem [quy tắc nội dung](CHINESE_CONTENT_RULES.md) và [cách tạo âm thanh](LEARNING_CONTENT.md#7-speech).
