package com.ems.leave;

import com.ems.organization.entity.PublicHoliday;
import com.ems.organization.repository.PublicHolidayRepository;
import com.ems.settings.SettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("WorkingDayCalculator — jours ouvrés et jours fériés")
class WorkingDayCalculatorTest {

    private SettingsService settingsService;
    private PublicHolidayRepository holidayRepository;
    private WorkingDayCalculator calculator;

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 21);
    private static final LocalDate TUESDAY = LocalDate.of(2026, 12, 22);
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 12, 23);
    private static final LocalDate THURSDAY = LocalDate.of(2026, 12, 24);
    private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 25);
    private static final LocalDate SATURDAY = LocalDate.of(2026, 12, 26);
    private static final LocalDate SUNDAY = LocalDate.of(2026, 12, 27);

    @BeforeEach
    void setUp() {
        settingsService = mock(SettingsService.class);
        holidayRepository = mock(PublicHolidayRepository.class);
        calculator = new WorkingDayCalculator(settingsService, holidayRepository);
        when(settingsService.getWorkingDays()).thenReturn(Set.of(
                DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY));
    }

    private static PublicHoliday holiday(LocalDate date, String name) {
        PublicHoliday h = new PublicHoliday();
        h.setHolidayDate(date);
        h.setName(name);
        return h;
    }

    @Test
    @DisplayName("exclut le week-end du décompte des jours ouvrés")
    void countsWeekdaysOnly() {
        when(holidayRepository.findByHolidayDateBetweenOrderByHolidayDateAsc(MONDAY, SUNDAY)).thenReturn(List.of());
        assertThat(calculator.countWorkingDays(MONDAY, SUNDAY)).isEqualTo(5);
    }

    @Test
    @DisplayName("exclut les jours fériés des jours ouvrés")
    void excludesPublicHolidays() {
        when(holidayRepository.findByHolidayDateBetweenOrderByHolidayDateAsc(MONDAY, SUNDAY))
                .thenReturn(List.of(holiday(THURSDAY, "Jour férié de test")));
        assertThat(calculator.countWorkingDays(MONDAY, SUNDAY)).isEqualTo(4);
    }

    @Test
    @DisplayName("un jour férié tombant un week-end ne change rien")
    void holidayOnWeekendHasNoEffect() {
        when(holidayRepository.findByHolidayDateBetweenOrderByHolidayDateAsc(MONDAY, SUNDAY))
                .thenReturn(List.of(holiday(SATURDAY, "Férié samedi")));
        assertThat(calculator.countWorkingDays(MONDAY, SUNDAY)).isEqualTo(5);
    }

    @Test
    @DisplayName("renvoie 0 si la date de fin précède la date de début")
    void returnsZeroWhenEndBeforeStart() {
        assertThat(calculator.countWorkingDays(FRIDAY, MONDAY)).isZero();
        assertThat(calculator.countWorkingDays(WEDNESDAY, WEDNESDAY)).isEqualTo(1);
    }

    @Test
    @DisplayName("respecte les jours travaillés configurés (semaine personnalisée)")
    void honoursConfiguredWorkingDays() {
        when(settingsService.getWorkingDays()).thenReturn(Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY));
        when(holidayRepository.findByHolidayDateBetweenOrderByHolidayDateAsc(MONDAY, SUNDAY)).thenReturn(List.of());
        assertThat(calculator.countWorkingDays(MONDAY, SUNDAY)).isEqualTo(2);
    }

    @Test
    @DisplayName("isWorkingDay distingue jour ouvré, week-end et jour férié")
    void isWorkingDayChecksWeekdayAndHoliday() {
        when(holidayRepository.existsByHolidayDate(THURSDAY)).thenReturn(true);
        when(holidayRepository.existsByHolidayDate(any())).thenAnswer(invocation -> THURSDAY.equals(invocation.getArgument(0)));

        assertThat(calculator.isWorkingDay(TUESDAY)).isTrue();
        assertThat(calculator.isWorkingDay(WEDNESDAY)).isTrue();
        assertThat(calculator.isWorkingDay(THURSDAY)).isFalse();
        assertThat(calculator.isWorkingDay(SATURDAY)).isFalse();
        assertThat(calculator.isWorkingDay(SUNDAY)).isFalse();
    }
}
