# 제안 팔레트 대비 검산

계산일: 2026-11-23. 보고서 HEX를 sRGB 상대 휘도로 변환해 `(L밝음+0.05)/(L어두움+0.05)`를 계산했다. 불투명 단색 쌍 기준이며 실제 렌더 검증과 구별한다. 수치 반올림은 표시 시에만 적용했다.

| 역할 | 모드 | 전경 | 배경 | 대비 | 목표 | 결과 |
|---|---|---|---|---:|---:|---|
| primary / onPrimary | Light | `#FFFFFF` | `#006874` | 6.50:1 | 4.5:1 | PASS |
| primary / onPrimary | Dark | `#00363D` | `#80D5DD` | 7.82:1 | 4.5:1 | PASS |
| primaryContainer / onPrimaryContainer | Light | `#00363D` | `#D4F3F5` | 11.25:1 | 4.5:1 | PASS |
| primaryContainer / onPrimaryContainer | Dark | `#D4F3F5` | `#004F58` | 7.94:1 | 4.5:1 | PASS |
| secondary / onSecondary | Light | `#FFFFFF` | `#4A6267` | 6.49:1 | 4.5:1 | PASS |
| secondary / onSecondary | Dark | `#1C3439` | `#B1CBD0` | 7.70:1 | 4.5:1 | PASS |
| secondaryContainer / onSecondaryContainer | Light | `#102F34` | `#D0E7EB` | 11.03:1 | 4.5:1 | PASS |
| secondaryContainer / onSecondaryContainer | Dark | `#D0E7EB` | `#344C51` | 7.10:1 | 4.5:1 | PASS |
| tertiary / onTertiary | Light | `#FFFFFF` | `#525E91` | 6.23:1 | 4.5:1 | PASS |
| tertiary / onTertiary | Dark | `#242F60` | `#BBC5F8` | 7.55:1 | 4.5:1 | PASS |
| tertiaryContainer / onTertiaryContainer | Light | `#111A44` | `#DFE2FF` | 13.11:1 | 4.5:1 | PASS |
| tertiaryContainer / onTertiaryContainer | Dark | `#DFE2FF` | `#3B4778` | 6.98:1 | 4.5:1 | PASS |
| background / onBackground | Light | `#182124` | `#F6F8F9` | 15.38:1 | 4.5:1 | PASS |
| background / onBackground | Dark | `#E0E8EA` | `#101719` | 14.59:1 | 4.5:1 | PASS |
| surface / onSurface | Light | `#182124` | `#FFFFFF` | 16.38:1 | 4.5:1 | PASS |
| surface / onSurface | Dark | `#E0E8EA` | `#101719` | 14.59:1 | 4.5:1 | PASS |
| surfaceVariant / onSurfaceVariant | Light | `#46565C` | `#E1E9EC` | 6.22:1 | 4.5:1 | PASS |
| surfaceVariant / onSurfaceVariant | Dark | `#B9C9CF` | `#283438` | 7.52:1 | 4.5:1 | PASS |
| error / onError | Light | `#FFFFFF` | `#BA1A1A` | 6.46:1 | 4.5:1 | PASS |
| error / onError | Dark | `#690005` | `#FFB4AB` | 7.72:1 | 4.5:1 | PASS |
| errorContainer / onErrorContainer | Light | `#410002` | `#FFDAD6` | 13.26:1 | 4.5:1 | PASS |
| errorContainer / onErrorContainer | Dark | `#FFDAD6` | `#93000A` | 7.24:1 | 4.5:1 | PASS |
| warningContainer | Light | `#3E2B00` | `#FFF0CE` | 12.00:1 | 4.5:1 | PASS |
| warning on surface | Light | `#805600` | `#FFFFFF` | 6.46:1 | 4.5:1 | PASS |
| warningContainer | Dark | `#FFE3A3` | `#493500` | 9.35:1 | 4.5:1 | PASS |
| warning on surface | Dark | `#F5C86A` | `#101719` | 11.52:1 | 4.5:1 | PASS |
| successContainer | Light | `#123C29` | `#D8F2E2` | 10.40:1 | 4.5:1 | PASS |
| success on surface | Light | `#236747` | `#FFFFFF` | 6.77:1 | 4.5:1 | PASS |
| successContainer | Dark | `#C0EED2` | `#173D2B` | 9.43:1 | 4.5:1 | PASS |
| success on surface | Dark | `#9BD8B5` | `#101719` | 11.12:1 | 4.5:1 | PASS |
| infoContainer | Light | `#123D63` | `#DFEEFF` | 9.51:1 | 4.5:1 | PASS |
| info on surface | Light | `#245C8E` | `#FFFFFF` | 7.01:1 | 4.5:1 | PASS |
| infoContainer | Dark | `#D0E4FF` | `#173C60` | 8.76:1 | 4.5:1 | PASS |
| info on surface | Dark | `#A6CDFF` | `#101719` | 11.05:1 | 4.5:1 | PASS |
| Teal | Light | `#00363D` | `#D4F3F5` | 11.25:1 | 4.5:1 | PASS |
| Teal | Dark | `#D4F3F5` | `#004F58` | 7.94:1 | 4.5:1 | PASS |
| Blue | Light | `#163E70` | `#DCEBFF` | 8.88:1 | 4.5:1 | PASS |
| Blue | Dark | `#DCEBFF` | `#163E70` | 8.88:1 | 4.5:1 | PASS |
| Violet | Light | `#493178` | `#EAE2FF` | 8.44:1 | 4.5:1 | PASS |
| Violet | Dark | `#EAE2FF` | `#493178` | 8.44:1 | 4.5:1 | PASS |
| Rose | Light | `#71334E` | `#F9E0EA` | 7.38:1 | 4.5:1 | PASS |
| Rose | Dark | `#F9E0EA` | `#71334E` | 7.38:1 | 4.5:1 | PASS |
| Amber | Light | `#644B0B` | `#FAEDCD` | 7.07:1 | 4.5:1 | PASS |
| Amber | Dark | `#FAEDCD` | `#644B0B` | 7.07:1 | 4.5:1 | PASS |
| Sage | Light | `#304D2A` | `#DFEEDB` | 7.83:1 | 4.5:1 | PASS |
| Sage | Dark | `#DFEEDB` | `#304D2A` | 7.83:1 | 4.5:1 | PASS |
| 본문 | Light | `#182124` | `#FFFFFF` | 16.38:1 | 4.5:1 | PASS |
| 메타데이터 | Light | `#46565C` | `#FFFFFF` | 7.65:1 | 4.5:1 | PASS |
| 필수 윤곽 | Light | `#6B7B81` | `#FFFFFF` | 4.40:1 | 3.0:1 | PASS |
| 표면 본문 | Light | `#182124` | `#F0F4F5` | 14.79:1 | 4.5:1 | PASS |
| 표면 본문 | Light | `#182124` | `#E9EFF1` | 14.11:1 | 4.5:1 | PASS |
| 표면 본문 | Light | `#182124` | `#E1E9EC` | 13.32:1 | 4.5:1 | PASS |
| 표면 본문 | Light | `#182124` | `#DAE3E6` | 12.57:1 | 4.5:1 | PASS |
| 본문 | Dark | `#E0E8EA` | `#101719` | 14.59:1 | 4.5:1 | PASS |
| 메타데이터 | Dark | `#B9C9CF` | `#101719` | 10.63:1 | 4.5:1 | PASS |
| 필수 윤곽 | Dark | `#89999F` | `#101719` | 6.15:1 | 3.0:1 | PASS |
| 표면 본문 | Dark | `#E0E8EA` | `#182123` | 13.20:1 | 4.5:1 | PASS |
| 표면 본문 | Dark | `#E0E8EA` | `#1D282B` | 12.15:1 | 4.5:1 | PASS |
| 표면 본문 | Dark | `#E0E8EA` | `#283438` | 10.31:1 | 4.5:1 | PASS |
| 표면 본문 | Dark | `#E0E8EA` | `#334044` | 8.63:1 | 4.5:1 | PASS |
