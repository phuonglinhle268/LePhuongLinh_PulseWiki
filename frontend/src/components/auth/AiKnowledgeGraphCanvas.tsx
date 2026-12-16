/**
 * Hệ thống hình minh họa Mạng Tri thức AI (AI Knowledge Graph & Editorial Document Network)
 * dành riêng cho màn hình Đăng nhập và Đăng ký Workspace.
 *
 * Gồm 2 thành phần phối hợp chặt chẽ theo đúng bảng màu Fresh Warm Editorial (Terracotta + AI Teal + Ivory):
 * 1. AuthAmbientBackdrop: Nền chuyển sắc đa chiều, vầng sáng trôi nhẹ và mạng lưới chòm sao xuyên suốt
 *    từ trái sang phải phía sau form để toàn trang liền mạch và có chiều sâu.
 * 2. AiKnowledgeGraphArtwork: Hình minh họa vector AI Knowledge Graph ở vùng bên trái — kết hợp
 *    tâm xung AI màu Terracotta phát sóng, các nút đồ thị ngữ nghĩa nối cong mềm mại và các cụm
 *    tài liệu Wiki / khiên bảo mật / phòng ban chuyển động tinh tế.
 */

/** Lớp nền đa chiều & mạng kết nối xuyên suốt toàn màn hình (xuyên phía sau khung Form). */
export function AuthAmbientBackdrop() {
  return (
    <div
      aria-hidden="true"
      className="pointer-events-none fixed inset-0 overflow-hidden select-none"
    >
      {/* Lớp lưới chấm giấy Editorial tinh tế */}
      <div className="absolute inset-0 bg-editorial-dots opacity-55" />

      {/* Vầng sáng ấm Terracotta (góc trên-trái) */}
      <div className="animate-orb-drift absolute -top-24 -left-20 w-[440px] h-[440px] rounded-full bg-brand/[0.13] blur-3xl" />

      {/* Vầng sáng AI Teal (góc dưới-phải, tạo chiều sâu phía sau Form) */}
      <div
        className="animate-orb-drift absolute -bottom-28 right-[-6%] w-[480px] h-[480px] rounded-full bg-ai/[0.14] blur-3xl"
        style={{ animationDelay: "-5s" }}
      />

      {/* Vầng sáng trung tâm dịu nhẹ */}
      <div className="absolute top-[38%] left-[44%] w-[320px] h-[320px] rounded-full bg-[#E8C8B0]/25 blur-3xl" />

      {/* Chòm sao tri thức chạy xuyên mượt từ trái sang phải qua phía sau thẻ Form */}
      <svg
        viewBox="0 0 1440 900"
        preserveAspectRatio="xMidYMid slice"
        className="absolute inset-0 w-full h-full opacity-75"
        fill="none"
      >
        {/* Các đường cong kết nối xuyên suốt toàn khung màn hình */}
        <path
          d="M 480 430 C 680 390, 820 260, 1080 180 C 1220 138, 1340 165, 1440 120"
          stroke="url(#bg-thread-warm)"
          strokeWidth="1.2"
          strokeDasharray="4 6"
          className="animate-flow-dash-slow"
        />
        <path
          d="M 520 510 C 740 530, 910 470, 1140 540 C 1265 578, 1355 540, 1450 490"
          stroke="url(#bg-thread-teal)"
          strokeWidth="1.2"
          strokeDasharray="3 6"
          className="animate-flow-dash"
        />
        <path
          d="M 430 610 C 660 690, 880 730, 1190 770 C 1300 785, 1380 740, 1460 700"
          stroke="#2B7A78"
          strokeOpacity="0.16"
          strokeWidth="1"
        />
        <path
          d="M 960 60 C 1030 160, 1120 210, 1260 270 C 1340 305, 1390 365, 1430 430"
          stroke="#C85A3F"
          strokeOpacity="0.16"
          strokeWidth="1"
        />
        <path
          d="M 1080 180 L 1260 270 L 1140 540 L 1330 640 L 1190 770"
          stroke="#1C1917"
          strokeOpacity="0.08"
          strokeWidth="1"
        />

        {/* Các nút chòm sao tinh tế phía góc phải & sau lưng thẻ Form */}
        <g opacity="0.7">
          <circle cx="1080" cy="180" r="5" fill="#FFFFFF" stroke="#C85A3F" strokeWidth="1.5" />
          <circle cx="1260" cy="270" r="6.5" fill="#2B7A78" fillOpacity="0.2" />
          <circle cx="1260" cy="270" r="3" fill="#2B7A78" />
          <circle cx="1360" cy="160" r="4" fill="#C85A3F" fillOpacity="0.45" />
          <circle cx="1330" cy="640" r="7" fill="#C85A3F" fillOpacity="0.16" />
          <circle cx="1330" cy="640" r="3.2" fill="#C85A3F" />
          <circle cx="1190" cy="770" r="5" fill="#FFFFFF" stroke="#2B7A78" strokeWidth="1.5" />
          <circle cx="890" cy="120" r="3.5" fill="#1C1917" fillOpacity="0.22" />
          <circle cx="770" cy="785" r="4" fill="#2B7A78" fillOpacity="0.32" />
        </g>

        <defs>
          <linearGradient id="bg-thread-warm" x1="480" y1="430" x2="1440" y2="120">
            <stop offset="0%" stopColor="#C85A3F" stopOpacity="0.34" />
            <stop offset="55%" stopColor="#C85A3F" stopOpacity="0.16" />
            <stop offset="100%" stopColor="#2B7A78" stopOpacity="0.26" />
          </linearGradient>
          <linearGradient id="bg-thread-teal" x1="520" y1="510" x2="1450" y2="490">
            <stop offset="0%" stopColor="#2B7A78" stopOpacity="0.32" />
            <stop offset="60%" stopColor="#1C1917" stopOpacity="0.12" />
            <stop offset="100%" stopColor="#C85A3F" stopOpacity="0.26" />
          </linearGradient>
        </defs>
      </svg>
    </div>
  );
}

/**
 * Hình minh họa trung tâm bên trái: Mạng Tri thức AI kết nối tài liệu Wiki,
 * phòng ban và lớp bảo vệ quyền truy cập quanh tâm xung Terracotta.
 */
export function AiKnowledgeGraphArtwork() {
  return (
    <div className="relative w-full max-w-[560px] mx-auto select-none" aria-hidden="true">
      <svg
        viewBox="0 0 600 470"
        className="w-full h-auto overflow-visible drop-shadow-[0_18px_36px_rgba(28,25,23,0.06)]"
        fill="none"
      >
        <defs>
          {/* Chuyển sắc tâm xung AI Terracotta */}
          <radialGradient id="core-glow" cx="50%" cy="50%" r="50%">
            <stop offset="0%" stopColor="#C85A3F" stopOpacity="0.35" />
            <stop offset="60%" stopColor="#C85A3F" stopOpacity="0.08" />
            <stop offset="100%" stopColor="#C85A3F" stopOpacity="0" />
          </radialGradient>

          <linearGradient id="core-fill" x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="#E07254" />
            <stop offset="100%" stopColor="#B84B31" />
          </linearGradient>

          <linearGradient id="teal-node-fill" x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="#35918E" />
            <stop offset="100%" stopColor="#236664" />
          </linearGradient>

          <linearGradient id="paper-card" x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="#FFFFFF" />
            <stop offset="100%" stopColor="#FAF6F0" />
          </linearGradient>

          <linearGradient id="thread-orange" x1="0%" y1="0%" x2="100%" y2="0%">
            <stop offset="0%" stopColor="#C85A3F" stopOpacity="0.85" />
            <stop offset="100%" stopColor="#2B7A78" stopOpacity="0.35" />
          </linearGradient>
        </defs>

        {/* Vầng hào quang dịu quanh tâm mạng tri thức */}
        <circle cx="304" cy="238" r="138" fill="url(#core-glow)" />

        {/* Các vòng quỹ đạo tinh tế tạo chiều sâu */}
        <circle
          cx="304"
          cy="238"
          r="92"
          stroke="#2B7A78"
          strokeOpacity="0.16"
          strokeWidth="1"
          strokeDasharray="4 5"
        />
        <circle
          cx="304"
          cy="238"
          r="152"
          stroke="#1C1917"
          strokeOpacity="0.08"
          strokeWidth="1"
        />

        {/* Lưới đường cong mạng tri thức (Graph Edges) */}
        <g stroke="#292524" strokeOpacity="0.2" strokeWidth="1.2">
          {/* Kết nối từ Tài liệu Wiki trên-trái vào cụm nút */}
          <path d="M 136 112 C 185 112, 205 148, 224 176" />
          <path d="M 224 176 Q 262 198, 304 238" stroke="#C85A3F" strokeOpacity="0.45" />
          {/* Kết nối lên cụm Tổ chức / Sơ đồ trên-giữa */}
          <path d="M 326 84 C 324 134, 314 166, 304 238" />
          <path d="M 224 176 Q 272 128, 326 84" />
          {/* Kết nối sang Khiên bảo mật phải-trên */}
          <path d="M 304 238 Q 370 198, 428 172" stroke="#2B7A78" strokeOpacity="0.5" />
          <path d="M 428 172 C 468 156, 488 134, 512 118" />
          <path d="M 326 84 Q 388 118, 428 172" />
          {/* Kết nối xuống nút Tri thức dưới-trái */}
          <path d="M 118 288 C 166 286, 198 298, 228 312" />
          <path d="M 228 312 Q 268 278, 304 238" stroke="#C85A3F" strokeOpacity="0.45" />
          <path d="M 224 176 Q 204 244, 228 312" />
          {/* Kết nối xuống cụm Bảo mật / Phiên bản dưới-phải */}
          <path d="M 304 238 Q 354 282, 396 320" stroke="#2B7A78" strokeOpacity="0.5" />
          <path d="M 428 172 Q 438 250, 396 320" />
          <path d="M 228 312 Q 312 346, 396 320" />
          <path d="M 396 320 C 446 334, 474 352, 504 366" />
          {/* Đường phụ tạo mạng lưới đa kết nối như hình 3 & 4 */}
          <path d="M 176 226 Q 238 230, 304 238" />
          <path d="M 176 226 Q 196 196, 224 176" />
          <path d="M 176 226 Q 194 274, 228 312" />
          <path d="M 304 238 Q 308 312, 314 374" />
          <path d="M 228 312 Q 272 356, 314 374" />
          <path d="M 396 320 Q 358 358, 314 374" />
        </g>

        {/* Các luồng tín hiệu dữ liệu chạy mượt về tâm AI */}
        <g strokeLinecap="round">
          <path
            d="M 136 112 C 185 112, 205 148, 224 176 Q 262 198, 304 238"
            stroke="url(#thread-orange)"
            strokeWidth="2"
            strokeDasharray="6 18"
            className="animate-flow-dash"
          />
          <path
            d="M 512 118 C 488 134, 468 156, 428 172 Q 370 198, 304 238"
            stroke="#2B7A78"
            strokeOpacity="0.72"
            strokeWidth="2"
            strokeDasharray="5 19"
            className="animate-flow-dash-slow"
          />
          <path
            d="M 118 288 C 166 286, 198 298, 228 312 Q 268 278, 304 238"
            stroke="#C85A3F"
            strokeOpacity="0.68"
            strokeWidth="1.8"
            strokeDasharray="5 19"
            className="animate-flow-dash-slow"
          />
        </g>

        {/* === 4 MẢNH ĐỒ HỌA EDITORIAL (Tài liệu Wiki, Nhóm phòng ban, Bảo mật, Phiên bản) === */}

        {/* 1. Tài liệu Wiki (Trên-trái) */}
        <g className="animate-float-slow">
          <rect
            x="24"
            y="48"
            width="114"
            height="122"
            rx="14"
            fill="url(#paper-card)"
            stroke="#DFD8CE"
            strokeWidth="1.2"
          />
          {/* Đường nhấn Terracotta trên đầu trang tài liệu */}
          <rect x="38" y="64" width="26" height="22" rx="5" fill="#C85A3F" fillOpacity="0.16" />
          <rect x="44" y="70" width="14" height="10" rx="2.5" fill="#C85A3F" />
          {/* Dòng văn bản mô phỏng */}
          <rect x="72" y="67" width="50" height="5" rx="2.5" fill="#292524" fillOpacity="0.72" />
          <rect x="72" y="78" width="36" height="4" rx="2" fill="#6B625B" fillOpacity="0.45" />
          <rect x="38" y="98" width="84" height="4" rx="2" fill="#6B625B" fillOpacity="0.32" />
          <rect x="38" y="109" width="74" height="4" rx="2" fill="#6B625B" fillOpacity="0.28" />
          <rect x="38" y="120" width="60" height="4" rx="2" fill="#6B625B" fillOpacity="0.24" />
          {/* Các ô màu thẻ phân loại nhỏ ở chân tài liệu (cảm hứng hình 4) */}
          <rect x="38" y="138" width="16" height="14" rx="3.5" fill="#2B7A78" fillOpacity="0.85" />
          <rect x="60" y="138" width="16" height="14" rx="3.5" fill="#C85A3F" fillOpacity="0.85" />
          <rect x="82" y="138" width="16" height="14" rx="3.5" fill="#D4A359" fillOpacity="0.85" />
          <rect x="104" y="138" width="16" height="14" rx="3.5" fill="#E7E5E4" />
        </g>

        {/* 2. Khối sơ đồ tri thức nhỏ (Trên-giữa) */}
        <g className="animate-float-reverse">
          <rect
            x="272"
            y="18"
            width="108"
            height="66"
            rx="13"
            fill="url(#paper-card)"
            stroke="#DFD8CE"
            strokeWidth="1.2"
          />
          <circle cx="300" cy="40" r="6" fill="#2B7A78" />
          <circle cx="326" cy="60" r="5" fill="#C85A3F" />
          <circle cx="352" cy="38" r="5.5" fill="#292524" fillOpacity="0.8" />
          <path d="M 305 43 L 322 57 M 330 57 L 347 42 M 306 40 L 346 38" stroke="#6B625B" strokeOpacity="0.45" strokeWidth="1.2" />
          <rect x="288" y="71" width="76" height="3.5" rx="1.75" fill="#6B625B" fillOpacity="0.28" />
        </g>

        {/* 3. Cụm Thành viên / Phòng ban (Dưới-trái) */}
        <g className="animate-float-reverse" style={{ animationDelay: "-2s" }}>
          <rect
            x="18"
            y="240"
            width="102"
            height="94"
            rx="14"
            fill="url(#paper-card)"
            stroke="#DFD8CE"
            strokeWidth="1.2"
          />
          {/* Lưới 3x2 biểu tượng thành viên màu Editorial */}
          {[0, 1, 2].map((col) =>
            [0, 1].map((row) => {
              const cx = 42 + col * 27;
              const cy = 266 + row * 34;
              const fills = ["#2B7A78", "#C85A3F", "#292524", "#C85A3F", "#D4A359", "#2B7A78"];
              const fill = fills[row * 3 + col];
              return (
                <g key={`${col}-${row}`}>
                  <circle cx={cx} cy={cy} r="5.5" fill={fill} fillOpacity="0.88" />
                  <path
                    d={`M ${cx - 8} ${cy + 15} C ${cx - 8} ${cy + 9}, ${cx + 8} ${cy + 9}, ${cx + 8} ${cy + 15}`}
                    fill={fill}
                    fillOpacity="0.32"
                  />
                </g>
              );
            })
          )}
        </g>

        {/* 4. Chồng phiên bản tài liệu & trích dẫn AI (Phải-trên & Phải-dưới) */}
        <g className="animate-float-slow" style={{ animationDelay: "-1.6s" }}>
          {/* Lớp trang cũ phía sau (tượng trưng bảo toàn phiên bản) */}
          <rect
            x="512"
            y="62"
            width="68"
            height="84"
            rx="11"
            fill="#EDE5DA"
            stroke="#D9CFC1"
            strokeWidth="1.1"
          />
          <rect
            x="498"
            y="72"
            width="72"
            height="88"
            rx="12"
            fill="url(#paper-card)"
            stroke="#DFD8CE"
            strokeWidth="1.2"
          />
          <rect x="510" y="86" width="22" height="5" rx="2.5" fill="#2B7A78" />
          <rect x="510" y="99" width="48" height="4" rx="2" fill="#292524" fillOpacity="0.45" />
          <rect x="510" y="109" width="42" height="4" rx="2" fill="#6B625B" fillOpacity="0.3" />
          <rect x="510" y="119" width="34" height="4" rx="2" fill="#6B625B" fillOpacity="0.25" />
          {/* Badge trích dẫn [1] */}
          <rect x="510" y="134" width="24" height="14" rx="7" fill="#EFF8F7" stroke="#2B7A78" strokeOpacity="0.35" />
          <rect x="517" y="139" width="10" height="4" rx="2" fill="#2B7A78" />
        </g>

        <g className="animate-float-reverse" style={{ animationDelay: "-3.2s" }}>
          <rect
            x="488"
            y="324"
            width="92"
            height="84"
            rx="14"
            fill="url(#paper-card)"
            stroke="#DFD8CE"
            strokeWidth="1.2"
          />
          {/* Biểu tượng ổ khóa / bảo vệ dữ liệu PII */}
          <circle cx="534" cy="358" r="17" fill="#EFF8F7" stroke="#2B7A78" strokeOpacity="0.3" />
          <path
            d="M528 358 v-3.5 a6 6 0 0 1 12 0 V358"
            stroke="#2B7A78"
            strokeWidth="2"
            strokeLinecap="round"
          />
          <rect x="525" y="357" width="18" height="13" rx="3.5" fill="#2B7A78" />
          <circle cx="534" cy="363.5" r="1.8" fill="#FFFFFF" />
          <rect x="506" y="387" width="56" height="4" rx="2" fill="#6B625B" fillOpacity="0.35" />
        </g>

        {/* === CÁC NÚT ĐỒ THỊ NGỮ NGHĨA (GRAPH NODES) === */}

        {/* Nút vệ tinh Teal trên-trái */}
        <g>
          <circle cx="224" cy="176" r="18" fill="#FFFFFF" stroke="#2B7A78" strokeWidth="1.6" />
          <circle cx="224" cy="176" r="12" fill="url(#teal-node-fill)" />
          <path d="M219 176 h10 M224 171 v10" stroke="#FFFFFF" strokeWidth="1.7" strokeLinecap="round" />
        </g>

        {/* Nút vệ tinh Khiên bảo mật phải-trên */}
        <g>
          <circle cx="428" cy="172" r="20" fill="#FFFFFF" stroke="#2B7A78" strokeWidth="1.6" />
          <circle cx="428" cy="172" r="14" fill="url(#teal-node-fill)" />
          <path
            d="M428 164 l6.5 2.6 v4.2 c0 3.8-2.7 6.8-6.5 8.1-3.8-1.3-6.5-4.3-6.5-8.1v-4.2l6.5-2.6z"
            stroke="#FFFFFF"
            strokeWidth="1.5"
            strokeLinejoin="round"
          />
        </g>

        {/* Nút vệ tinh Charcoal dưới-trái */}
        <g>
          <circle cx="228" cy="312" r="15" fill="#FFFFFF" stroke="#292524" strokeOpacity="0.35" strokeWidth="1.5" />
          <circle cx="228" cy="312" r="9.5" fill="#292524" />
          <circle cx="228" cy="312" r="3" fill="#FDF3F0" />
        </g>

        {/* Nút vệ tinh Teal dưới-phải */}
        <g>
          <circle cx="396" cy="320" r="16" fill="#FFFFFF" stroke="#2B7A78" strokeWidth="1.5" />
          <circle cx="396" cy="320" r="10.5" fill="url(#teal-node-fill)" />
          <circle cx="396" cy="320" r="3.2" fill="#FFFFFF" />
        </g>

        {/* Các nút nhỏ điểm xuyết như hình 3 */}
        <circle cx="176" cy="226" r="8.5" fill="#FFFFFF" stroke="#292524" strokeOpacity="0.3" strokeWidth="1.4" />
        <circle cx="176" cy="226" r="4.8" fill="#292524" />

        <circle cx="314" cy="374" r="9" fill="#FFFFFF" stroke="#C85A3F" strokeOpacity="0.45" strokeWidth="1.5" />
        <circle cx="314" cy="374" r="5" fill="#C85A3F" />

        <circle cx="364" cy="134" r="5.5" fill="#D4A359" />
        <circle cx="256" cy="264" r="4.5" fill="#C85A3F" fillOpacity="0.7" />
        <circle cx="362" cy="252" r="5" fill="#2B7A78" fillOpacity="0.75" />
        <circle cx="196" cy="370" r="6" fill="#292524" fillOpacity="0.65" />

        {/* === TÂM XUNG AI TRUNG TÂM (TERRACOTTA PULSE CORE) === */}
        <g>
          {/* Hai vòng sóng lan tỏa nhịp nhàng */}
          <circle
            cx="304"
            cy="238"
            r="26"
            stroke="#C85A3F"
            strokeWidth="1.8"
            className="animate-pulse-ring"
          />
          <circle
            cx="304"
            cy="238"
            r="26"
            stroke="#2B7A78"
            strokeWidth="1.4"
            className="animate-pulse-ring"
            style={{ animationDelay: "1.6s" }}
          />
          {/* Vòng viền trắng nâng khối */}
          <circle cx="304" cy="238" r="29" fill="#FFFFFF" stroke="#C85A3F" strokeWidth="2" />
          {/* Tâm Terracotta */}
          <circle cx="304" cy="238" r="22" fill="url(#core-fill)" />
          {/* Biểu tượng mạng nút trắng tinh xảo bên trong tâm */}
          <circle cx="304" cy="238" r="3.4" fill="#FFFFFF" />
          <circle cx="295.5" cy="232.5" r="2.1" fill="#FDF3F0" />
          <circle cx="312.5" cy="232.5" r="2.1" fill="#FDF3F0" />
          <circle cx="304" cy="248" r="2.1" fill="#FDF3F0" />
          <path
            d="M304 238 L295.5 232.5 M304 238 L312.5 232.5 M304 238 L304 248"
            stroke="#FFFFFF"
            strokeWidth="1.4"
            strokeLinecap="round"
          />
        </g>
      </svg>
    </div>
  );
}

/**
 * Phiên bản chòm sao Mạng Tri thức AI tinh gọn dùng trang trí nền Hero của Trang chủ & Trang Quản trị,
 * bảo đảm sự liền mạch tuyệt đối với màn hình Đăng nhập / Đăng ký mà không gây rối chữ.
 */
export function HeroKnowledgeConstellation() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 460 220"
      className="pointer-events-none select-none absolute right-0 top-0 h-full w-auto max-w-[65%] opacity-80"
      fill="none"
    >
      <defs>
        <linearGradient id="hero-line-warm" x1="40" y1="180" x2="430" y2="30">
          <stop offset="0%" stopColor="#C85A3F" stopOpacity="0.1" />
          <stop offset="50%" stopColor="#C85A3F" stopOpacity="0.38" />
          <stop offset="100%" stopColor="#2B7A78" stopOpacity="0.32" />
        </linearGradient>
        <linearGradient id="hero-core" x1="0%" y1="0%" x2="100%" y2="100%">
          <stop offset="0%" stopColor="#E07254" />
          <stop offset="100%" stopColor="#C85A3F" />
        </linearGradient>
      </defs>

      {/* Đường nối cong chạy xuyên qua nền Hero */}
      <path
        d="M 40 185 C 125 148, 178 135, 258 106 C 325 82, 372 64, 438 38"
        stroke="url(#hero-line-warm)"
        strokeWidth="1.4"
        strokeDasharray="5 7"
        className="animate-flow-dash-slow"
      />
      <path
        d="M 110 38 C 172 78, 212 96, 258 106 C 312 118, 366 154, 436 180"
        stroke="#2B7A78"
        strokeOpacity="0.22"
        strokeWidth="1.2"
      />
      <path
        d="M 258 106 Q 318 42, 368 48 M 258 106 Q 294 166, 356 176 M 186 142 Q 214 68, 266 40"
        stroke="#1C1917"
        strokeOpacity="0.12"
        strokeWidth="1"
      />

      {/* Các nút đồ thị vệ tinh */}
      <circle cx="186" cy="142" r="5" fill="#FFFFFF" stroke="#292524" strokeOpacity="0.3" strokeWidth="1.4" />
      <circle cx="266" cy="40" r="6" fill="#FFFFFF" stroke="#2B7A78" strokeWidth="1.5" />
      <circle cx="266" cy="40" r="2.6" fill="#2B7A78" />
      <circle cx="368" cy="48" r="10" fill="#FFFFFF" stroke="#2B7A78" strokeOpacity="0.55" strokeWidth="1.4" />
      <circle cx="368" cy="48" r="5.5" fill="#2B7A78" />
      <circle cx="356" cy="176" r="7" fill="#FFFFFF" stroke="#C85A3F" strokeOpacity="0.5" strokeWidth="1.4" />
      <circle cx="356" cy="176" r="3.2" fill="#C85A3F" />
      <circle cx="424" cy="116" r="4.5" fill="#D4A359" fillOpacity="0.8" />

      {/* Tâm xung AI nhỏ đồng bộ với màn hình Đăng nhập */}
      <circle
        cx="258"
        cy="106"
        r="16"
        stroke="#C85A3F"
        strokeWidth="1.4"
        className="animate-pulse-ring"
      />
      <circle cx="258" cy="106" r="17" fill="#FFFFFF" stroke="#C85A3F" strokeWidth="1.6" />
      <circle cx="258" cy="106" r="11.5" fill="url(#hero-core)" />
      <circle cx="258" cy="106" r="3" fill="#FFFFFF" />
    </svg>
  );
}

