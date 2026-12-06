package com.quachduchuy.config;

import java.util.List;

/**
 * Dữ liệu mẫu để demo: homestay ở nhiều vùng miền kèm phòng và đánh giá.
 * Ảnh nằm trong static/images/sample (nguồn Unsplash, dùng theo Unsplash License) nên chạy được khi không có mạng.
 */
final class SampleData {

    private SampleData() {
    }

    record Room(String name, long price, int capacity, String image, String description) {
    }

    /** reviewer là chỉ số trong {@link #REVIEWERS}. */
    record Review(int reviewer, int rating, String comment) {
    }

    record Home(String name, String city, String address, String description, String amenities,
                String image, List<Room> rooms, List<Review> reviews) {
    }

    /** Người đánh giá mẫu: tài khoản có mật khẩu ngẫu nhiên không ai biết, chỉ để hiện tên dưới đánh giá. */
    static final List<String> REVIEWERS = List.of(
            "Nguyễn Minh Anh", "Lê Hoàng Nam", "Phạm Thu Hà", "Trần Quốc Bảo", "Vũ Khánh Linh");

    private static String img(String file) {
        return "/images/sample/" + file + ".jpg";
    }

    /** Ba homestay gốc của dữ liệu mẫu. */
    static final List<Home> BASE = List.of(
            new Home("Mây Lang Thang Homestay", "Đà Lạt", "12 Đường Trần Hưng Đạo, Phường 10, Đà Lạt",
                    "Homestay gỗ thông giữa đồi, săn mây buổi sáng, cách chợ Đà Lạt 2km.",
                    "Wifi, Bữa sáng, Chỗ đậu xe, Lò sưởi", img("da-lat"),
                    List.of(new Room("Phòng đôi view đồi thông", 550_000, 2, img("da-lat-1"),
                                    "Phòng sạch sẽ, đầy đủ tiện nghi, có phòng tắm riêng."),
                            new Room("Phòng gia đình gác mái", 900_000, 4, img("da-lat-2"),
                                    "Gác mái rộng cho cả nhà, cửa sổ nhìn ra đồi thông.")),
                    List.of(new Review(0, 5, "Săn mây buổi sáng đẹp mê, chủ nhà nhiệt tình chỉ chỗ ăn sáng ngon. Phòng gỗ ấm áp, đêm lạnh vẫn ngủ ngon."),
                            new Review(2, 5, "View đồi thông tuyệt vời, lò sưởi ở phòng khách rất có không khí. Sẽ quay lại."),
                            new Review(3, 4, "Phòng sạch, chủ nhà dễ thương. Đường vào hơi dốc, đi xe máy cần cẩn thận."),
                            new Review(4, 4, "Bữa sáng ngon, chụp ảnh đẹp. Wifi đôi lúc chập chờn."))),
            new Home("Phố Cổ Lantern House", "Hội An", "45 Nguyễn Thị Minh Khai, Hội An, Quảng Nam",
                    "Nhà cổ cải tạo, đi bộ 5 phút tới phố đèn lồng, miễn phí xe đạp.",
                    "Wifi, Xe đạp miễn phí, Bể bơi, Bữa sáng", img("hoi-an"),
                    List.of(new Room("Phòng tiêu chuẩn sân vườn", 450_000, 2, img("hoi-an-1"),
                                    "Phòng sạch sẽ, đầy đủ tiện nghi, có phòng tắm riêng."),
                            new Room("Phòng deluxe ban công", 750_000, 3, img("hoi-an-2"),
                                    "Ban công nhìn ra sân vườn, giường lớn, có bồn tắm.")),
                    List.of(new Review(1, 5, "Đi bộ 5 phút là tới phố đèn lồng, xe đạp miễn phí rất tiện. Bể bơi mát."),
                            new Review(2, 5, "Nhà cổ cải tạo đẹp, nhân viên tư vấn lịch trình chu đáo."),
                            new Review(4, 4, "Phòng deluxe có ban công đẹp, buổi tối hơi ồn vì gần phố đi bộ."))),
            new Home("Sapa Cloud Valley", "Sa Pa", "Bản Cát Cát, Sa Pa, Lào Cai",
                    "Nhà sàn nhìn thung lũng Mường Hoa, có tour trekking bản làng.",
                    "Wifi, Bữa sáng, Tour trekking, Lò sưởi", img("sa-pa"),
                    List.of(new Room("Phòng dorm 6 giường", 200_000, 1, img("sa-pa-1"),
                                    "Giường tầng sạch sẽ cho người đi bụi, có tủ khóa riêng."),
                            new Room("Bungalow view thung lũng", 1_200_000, 2, img("sa-pa-2"),
                                    "Bungalow riêng biệt, cửa kính lớn nhìn thung lũng.")),
                    List.of(new Review(0, 5, "Nhà sàn nhìn thung lũng Mường Hoa đẹp ngỡ ngàng, trekking bản làng rất đáng thử."),
                            new Review(3, 4, "Bungalow view đẹp nhưng trời lạnh, nên mang áo ấm. Chủ nhà cho mượn chăn thêm."),
                            new Review(1, 3, "Cảnh đẹp, bữa tối ngon. Nước nóng buổi sáng yếu, mong cải thiện."))));

    /** Homestay thêm cho phong phú: biển, núi, phố thị và nhiều tầm giá. */
    static final List<Home> SHOWCASE = List.of(
            new Home("Biển Xanh Bungalow", "Phú Quốc", "Đường Trần Hưng Đạo, Dương Đông, Phú Quốc, Kiên Giang",
                    "Bungalow lợp lá cách bãi biển vài chục bước chân, hoàng hôn rực đỏ mỗi chiều, cách chợ đêm Dương Đông 3km.",
                    "Wifi, Bữa sáng, Cho thuê xe máy, Hồ bơi, Gần biển", img("phu-quoc"),
                    List.of(new Room("Bungalow sát biển", 1_350_000, 2, img("phu-quoc-1"),
                                    "Bungalow riêng có hiên nhìn ra biển, giường đôi, điều hòa."),
                            new Room("Phòng đôi ban công", 850_000, 2, img("phu-quoc-2"),
                                    "Phòng ấm cúng ốp gỗ, ban công hướng vườn dừa.")),
                    List.of(new Review(1, 5, "Bungalow cách biển vài bước chân, sáng dậy nghe tiếng sóng. Ngắm hoàng hôn từ hiên cực chill."),
                            new Review(3, 5, "Chủ nhà cho thuê xe máy giá hợp lý, chỉ đường đi chợ đêm và Hòn Thơm rất nhiệt tình."),
                            new Review(4, 4, "Phòng đẹp, bữa sáng ngon. Trưa nắng gắt nên nhớ mang kem chống nắng, nước biển gần bờ hơi đục."))),
            new Home("Nắng Mai Ocean Villa", "Nha Trang", "Đường Trần Phú, Lộc Thọ, Nha Trang, Khánh Hòa",
                    "Villa nhìn thẳng ra vịnh Nha Trang, hồ bơi vô cực trên vách đá, ăn sáng buffet hải sản.",
                    "Wifi, Bữa sáng buffet, Hồ bơi vô cực, Đưa đón sân bay, Gần biển", img("nha-trang"),
                    List.of(new Room("Phòng hướng biển", 1_200_000, 3, img("nha-trang-1"),
                                    "Cửa kính lớn nhìn ra vịnh, giường king, ban công riêng."),
                            new Room("Suite hồ bơi vô cực", 2_600_000, 4, img("nha-trang-2"),
                                    "Suite hai giường, bước ra là hồ bơi vô cực nhìn biển.")),
                    List.of(new Review(0, 5, "Hồ bơi vô cực nhìn ra vịnh quá đỉnh, buffet sáng nhiều hải sản."),
                            new Review(2, 4, "Phòng hướng biển thoáng, sạch. Cuối tuần đông nên khá ồn quanh hồ bơi."),
                            new Review(3, 5, "Phục vụ chu đáo, hỗ trợ đặt tour bốn đảo giá tốt."))),
            new Home("Hồ Tây Loft", "Hà Nội", "Phố Quảng An, Tây Hồ, Hà Nội",
                    "Căn hộ gác xép ven Hồ Tây, đi bộ ra quán cà phê, cách Lăng Bác khoảng 6km.",
                    "Wifi, Bếp riêng, Máy giặt, Ban công, Thang máy", img("ha-noi-ho-tay"),
                    List.of(new Room("Studio ban công", 650_000, 2, img("ha-noi-ho-tay-1"),
                                    "Studio sáng sủa nhiều cây xanh, ban công nhìn xuống phố."),
                            new Room("Căn hộ 2 phòng ngủ", 1_100_000, 4, img("ha-noi-ho-tay-2"),
                                    "Căn hộ rộng có bếp và phòng khách, hợp nhóm bạn hoặc gia đình.")),
                    List.of(new Review(1, 5, "Căn hộ gác xép xinh xắn, ra Hồ Tây đạp xe buổi sáng rất thích."),
                            new Review(4, 4, "Vị trí yên tĩnh, đi taxi vào phố cổ khoảng 15 phút. Thang máy hơi nhỏ."),
                            new Review(2, 5, "Giường êm, bếp đầy đủ, chủ nhà phản hồi tin nhắn rất nhanh."))),
            new Home("Tràng An Garden House", "Ninh Bình", "Xóm Làng, Trường Yên, Hoa Lư, Ninh Bình",
                    "Nhà vườn giữa đồng lúa, cách bến thuyền Tràng An 3km, thuê xe đạp khám phá hang động.",
                    "Wifi, Bữa sáng, Xe đạp miễn phí, Sân vườn, Bếp chung", img("ninh-binh"),
                    List.of(new Room("Nhà gỗ sân vườn", 500_000, 2, img("ninh-binh-1"),
                                    "Nhà gỗ nhỏ giữa vườn cây, hiên nhìn ra đồng lúa."),
                            new Room("Phòng gia đình", 800_000, 4, img("ninh-binh-2"),
                                    "Phòng rộng sáng sủa, hai giường đôi, bàn ăn riêng.")),
                    List.of(new Review(0, 5, "Không gian xanh mát, đạp xe qua đồng lúa buổi chiều đẹp như tranh."),
                            new Review(3, 5, "Bữa tối cơm niêu, dê núi chủ nhà nấu rất ngon. Gần bến thuyền Tràng An."),
                            new Review(4, 3, "Nhà đẹp nhưng buổi tối muỗi nhiều, nên xin thêm nhang muỗi."))),
            new Home("Mây Núi Homestay", "Hà Giang", "Thôn Lô Lô Chải, Lũng Cú, Đồng Văn, Hà Giang",
                    "Nhà sàn nhìn xuống thung lũng, săn mây, ngắm hoa tam giác mạch, bữa tối quanh bếp lửa.",
                    "Wifi yếu, Bữa tối bếp lửa, Cho thuê xe máy, Săn mây, Lò sưởi", img("ha-giang"),
                    List.of(new Room("Nhà sàn view hồ", 450_000, 3, img("ha-giang-1"),
                                    "Nhà sàn gỗ ven hồ, ba nệm trải sàn, chăn dày giữ ấm."),
                            new Room("Phòng kính ngắm núi", 900_000, 2, img("ha-giang-2"),
                                    "Phòng có vách kính nhìn núi, ngắm bình minh ngay trên giường.")),
                    List.of(new Review(1, 5, "Săn mây ngay trước nhà sàn, bếp lửa buổi tối ấm cúng, chủ nhà người Lô Lô rất thân thiện."),
                            new Review(2, 4, "Cảnh đẹp thật sự, đường lên khá khó đi nên cần chạy xe cẩn thận."),
                            new Review(3, 4, "Phòng kính ngắm núi đẹp lúc bình minh. Sóng điện thoại yếu, wifi chập chờn."))),
            new Home("Vườn Xưa Huế", "Huế", "Kiệt 12 Lê Lợi, Phú Hội, Huế",
                    "Nhà vườn kiểu cổ giữa trung tâm, ăn sáng bún bò Huế, đạp xe ra Đại Nội 10 phút.",
                    "Wifi, Bữa sáng, Xe đạp miễn phí, Sân vườn, Chỗ đậu xe", img("hue"),
                    List.of(new Room("Phòng gia đình nhà vườn", 700_000, 4, img("hue-1"),
                                    "Phòng rộng kiểu nhà vườn Huế, đồ gỗ cổ, cửa nhìn ra sân."),
                            new Room("Phòng đôi gác xép", 520_000, 2, img("hue-2"),
                                    "Gác xép ấm cúng, giường đôi, ánh sáng tự nhiên.")),
                    List.of(new Review(0, 5, "Nhà vườn yên tĩnh, bún bò Huế sáng ngon, đạp xe ra Đại Nội chỉ 10 phút."),
                            new Review(4, 5, "Chủ nhà kể chuyện Huế xưa rất có duyên, phòng mát mẻ."),
                            new Review(1, 4, "Giá hợp lý, sạch sẽ. Ngõ nhỏ nên ô tô phải đỗ xa vài chục mét."))),
            new Home("Cát Vàng Villa", "Mũi Né", "Đường Nguyễn Đình Chiểu, Hàm Tiến, Phan Thiết, Bình Thuận",
                    "Villa hồ bơi riêng cách đồi cát bay 4km, lý tưởng cho nhóm bạn, BBQ tối ngoài sân vườn.",
                    "Wifi, Hồ bơi riêng, BBQ, Bếp đầy đủ, Chỗ đậu xe", img("mui-ne"),
                    List.of(new Room("Villa 2 phòng ngủ", 2_200_000, 4, img("mui-ne-1"),
                                    "Villa hai phòng ngủ, hồ bơi riêng, khu BBQ ngoài trời."),
                            new Room("Villa 3 phòng ngủ", 3_200_000, 6, img("mui-ne-2"),
                                    "Villa rộng ba phòng ngủ, phòng khách lớn, hồ bơi và sân cỏ.")),
                    List.of(new Review(2, 5, "Nhóm 8 người ở villa 3 phòng ngủ vừa vặn, hồ bơi riêng sạch, BBQ tối rất vui."),
                            new Review(3, 4, "Villa đẹp, cách đồi cát khá xa nên cần thuê xe. Dọn dẹp sạch sẽ."),
                            new Review(0, 5, "Chủ nhà hỗ trợ đón từ ga, chuẩn bị sẵn than và bếp nướng."))),
            new Home("Biển Gió Villa", "Vũng Tàu", "Đường Thùy Vân, Thắng Tam, Vũng Tàu",
                    "Villa gần Bãi Sau, 5 phút ra biển, hợp đi cuối tuần từ TP Hồ Chí Minh, có bếp và sân BBQ.",
                    "Wifi, Bếp, Sân BBQ, Hồ bơi, Gần biển", img("vung-tau"),
                    List.of(new Room("Villa nguyên căn", 2_800_000, 8, img("vung-tau-1"),
                                    "Nguyên căn villa cho cả nhà, hồ bơi và sân thượng hóng gió biển."),
                            new Room("Căn hộ 1 phòng ngủ", 750_000, 2, img("vung-tau-2"),
                                    "Căn hộ nhỏ gọn cho cặp đôi, phòng khách sáng có bếp.")),
                    List.of(new Review(1, 4, "Đi từ Sài Gòn 2 tiếng, villa gần Bãi Sau rất tiện cho cuối tuần."),
                            new Review(4, 4, "Sân BBQ rộng, nhà đủ đồ bếp. Cuối tuần đường vào hơi kẹt xe."),
                            new Review(3, 5, "Cả gia đình ba thế hệ đều hài lòng, trẻ con mê hồ bơi."))),
            new Home("Sương Mù Cabin", "Đà Lạt", "Đường Mimosa, Phường 10, Đà Lạt",
                    "Cabin gỗ giữa rừng thông, có lò sưởi, đêm se lạnh, 10 phút vào trung tâm.",
                    "Wifi, Lò sưởi, Bếp nhỏ, BBQ, Chỗ đậu xe", img("da-lat-cabin"),
                    List.of(new Room("Cabin rừng thông", 780_000, 2, img("da-lat-cabin-1"),
                                    "Cabin gỗ riêng giữa rừng thông, lò sưởi và cửa sổ lớn."),
                            new Room("Cabin gia đình", 1_300_000, 4, img("da-lat-cabin-2"),
                                    "Cabin rộng có phòng khách ấm cúng, hai giường, bếp nhỏ.")),
                    List.of(new Review(0, 5, "Cabin gỗ giữa rừng thông, đêm đốt lò sưởi uống trà nóng rất chill."),
                            new Review(2, 5, "Không gian riêng tư, sáng ngắm sương mù. Chủ nhà tặng bộ cà phê pha phin."),
                            new Review(1, 4, "Đẹp nhưng cách trung tâm 10 phút xe, buổi tối nên đặt xe trước."))),
            new Home("Sài Gòn Skyline Apartment", "TP Hồ Chí Minh", "Đường Tôn Đức Thắng, Bến Nghé, Quận 1, TP Hồ Chí Minh",
                    "Căn hộ nhìn sông Sài Gòn, đi bộ tới Bitexco, gần chợ Bến Thành, tiện công tác kết hợp du lịch.",
                    "Wifi, Điều hòa, Bếp, Máy giặt, Tự check-in", img("sai-gon"),
                    List.of(new Room("Studio view sông", 950_000, 2, img("sai-gon-1"),
                                    "Studio sáng sủa, cửa kính lớn nhìn ra sông Sài Gòn."),
                            new Room("Căn hộ 1 phòng ngủ", 1_350_000, 3, img("sai-gon-2"),
                                    "Căn hộ một phòng ngủ, hồ bơi tầng thượng dùng chung.")),
                    List.of(new Review(3, 5, "Căn hộ nhìn sông Sài Gòn, buổi tối ngắm Bitexco lên đèn. Đi bộ tới Bến Thành tiện."),
                            new Review(4, 4, "Phòng sạch, vị trí trung tâm. Giờ cao điểm kẹt xe khá nhiều."),
                            new Review(1, 5, "Tiện đi công tác kết hợp ăn uống, tự check-in nhanh gọn."))),
            new Home("Vịnh Xanh Homestay", "Hạ Long", "Đường Hạ Long, Bãi Cháy, Hạ Long, Quảng Ninh",
                    "Homestay trên đồi nhìn ra vịnh Hạ Long, gần cảng tàu du ngoạn, ăn sáng hải sản.",
                    "Wifi, Bữa sáng hải sản, Hồ bơi, Đặt tour du thuyền, Gần biển", img("ha-long"),
                    List.of(new Room("Phòng view vịnh", 820_000, 2, img("ha-long-1"),
                                    "Phòng nhìn ra vịnh Hạ Long, ban công riêng ngắm hoàng hôn."),
                            new Room("Phòng hồ bơi", 1_050_000, 3, img("ha-long-2"),
                                    "Phòng mở thẳng ra hồ bơi, có ghế nằm ngoài hiên.")),
                    List.of(new Review(2, 5, "Nhìn thẳng ra vịnh, bữa sáng hải sản tươi, cách bến tàu 5 phút."),
                            new Review(0, 4, "Phòng đẹp, hồ bơi nhỏ nhưng sạch. Mùa mưa view bị mờ sương."),
                            new Review(3, 4, "Chủ nhà đặt giúp tour du thuyền giá tốt."))),
            new Home("Bà Nà Sky Stay", "Đà Nẵng", "Đường Võ Nguyên Giáp, Sơn Trà, Đà Nẵng",
                    "Biệt thự mái ngói gần biển Mỹ Khê, khoảng 30 phút tới Cầu Vàng Bà Nà Hills.",
                    "Wifi, Hồ bơi riêng, Bữa sáng, Đưa đón sân bay, Gần biển", img("da-nang"),
                    List.of(new Room("Villa hồ bơi", 2_400_000, 4, img("da-nang-1"),
                                    "Villa hiện đại, hồ bơi riêng, phòng khách mở ra sân vườn."),
                            new Room("Phòng đôi hồ bơi", 1_100_000, 2, img("da-nang-2"),
                                    "Phòng đôi nhìn ra hồ bơi, bồn tắm và giường lớn.")),
                    List.of(new Review(1, 5, "Villa hồ bơi riêng, gần biển Mỹ Khê, tối đi dạo cầu Rồng. Sạch và rộng."),
                            new Review(4, 5, "Chủ nhà chuẩn bị bữa sáng kiểu Việt, hỗ trợ tour Bà Nà rất nhiệt tình."),
                            new Review(2, 4, "Phòng đẹp nhưng ban đêm nghe hơi rõ tiếng máy bay."))));
}
