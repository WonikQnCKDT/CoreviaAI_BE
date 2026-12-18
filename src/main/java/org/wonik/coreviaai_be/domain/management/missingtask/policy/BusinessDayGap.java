package org.wonik.coreviaai_be.domain.management.missingtask.policy;

import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * 영업일(월~금, Asia/Seoul 날짜) 간격. 휴일 달력은 쓰지 않는다.
 * 기록일 다음 날부터 오늘까지 평일 수를 센다. 금요일에서 다음 수요일은 월·화·수 3일이다.
 */
public final class BusinessDayGap {

	private BusinessDayGap() {
	}

	public static int elapsedWeekdays(final LocalDate recordDate, final LocalDate today) {
		if (recordDate == null || today == null || !recordDate.isBefore(today)) {
			return 0;
		}
		int count = 0;
		for (LocalDate day = recordDate.plusDays(1); !day.isAfter(today); day = day.plusDays(1)) {
			final DayOfWeek dow = day.getDayOfWeek();
			if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY) {
				count++;
			}
		}
		return count;
	}
}
