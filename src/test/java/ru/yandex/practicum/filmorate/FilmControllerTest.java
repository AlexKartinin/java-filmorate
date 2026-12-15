package ru.yandex.practicum.filmorate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.yandex.practicum.filmorate.controller.FilmController;
import ru.yandex.practicum.filmorate.exception.NotFoundException;
import ru.yandex.practicum.filmorate.exception.ValidationException;
import ru.yandex.practicum.filmorate.model.Film;
import ru.yandex.practicum.filmorate.model.Genre;
import ru.yandex.practicum.filmorate.service.FilmService;
import ru.yandex.practicum.filmorate.storage.film.FilmStorage;
import ru.yandex.practicum.filmorate.storage.genre.GenreStorage;
import ru.yandex.practicum.filmorate.storage.user.UserStorage;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FilmControllerTest {

    private FilmController controller;
    private GenreStorage genreStorage;

    @BeforeEach
    void setUp() {
        FilmStorage filmStorage = mock(FilmStorage.class);
        when(filmStorage.add(any(Film.class))).thenAnswer(invocation -> {
            Film film = invocation.getArgument(0);
            film.setId(1);
            return film;
        });
        genreStorage = mock(GenreStorage.class);
        FilmService filmService = new FilmService(
                filmStorage,
                mock(UserStorage.class),
                genreStorage,
                null
        );
        controller = new FilmController(filmService);
    }

    private Film validFilm() {
        Film film = new Film();
        film.setName("Test Film");
        film.setDescription("Description");
        film.setReleaseDate(LocalDate.of(2000, 1, 1));
        film.setDuration(90);
        return film;
    }

    @Test
    void addFilmWithEmptyName() {
        Film film = validFilm();
        film.setName("");
        assertThrows(ValidationException.class, () -> controller.add(film));
    }

    @Test
    void addFilmWithNullName() {
        Film film = validFilm();
        film.setName(null);
        assertThrows(ValidationException.class, () -> controller.add(film));
    }

    @Test
    void addFilmWithDescription200Chars() {
        Film film = validFilm();
        film.setDescription("a".repeat(200));
        Film added = controller.add(film);
        assertEquals(1, added.getId());
    }

    @Test
    void addFilmWithDescription201Chars() {
        Film film = validFilm();
        film.setDescription("a".repeat(201));
        assertThrows(ValidationException.class, () -> controller.add(film));
    }

    @Test
    void addFilmWithReleaseDateOnCinemaBirthday() {
        Film film = validFilm();
        film.setReleaseDate(LocalDate.of(1895, 12, 28));
        Film added = controller.add(film);
        assertEquals(1, added.getId());
    }

    @Test
    void addFilmWithReleaseDateBeforeCinemaBirthday() {
        Film film = validFilm();
        film.setReleaseDate(LocalDate.of(1895, 12, 27));
        assertThrows(ValidationException.class, () -> controller.add(film));
    }

    @Test
    void addFilmWithPositiveDuration() {
        Film film = validFilm();
        film.setDuration(1);
        Film added = controller.add(film);
        assertEquals(1, added.getId());
    }

    @Test
    void addFilmWithZeroDuration() {
        Film film = validFilm();
        film.setDuration(0);
        assertThrows(ValidationException.class, () -> controller.add(film));
    }

    @Test
    void addFilmWithNegativeDuration() {
        Film film = validFilm();
        film.setDuration(-1);
        assertThrows(ValidationException.class, () -> controller.add(film));
    }

    @Test
    void addFilmLoadsUniqueGenresInSingleBatchQuery() {
        Film film = validFilm();
        film.setGenres(List.of(new Genre(2, null), new Genre(1, null), new Genre(2, null)));
        when(genreStorage.findByIds(any())).thenReturn(List.of(
                new Genre(1, "Комедия"),
                new Genre(2, "Драма")
        ));

        Film added = controller.add(film);

        assertEquals(List.of(new Genre(2, "Драма"), new Genre(1, "Комедия")), added.getGenres());
        verify(genreStorage).findByIds(any());
    }

    @Test
    void addFilmWithUnknownGenreThrowsNotFound() {
        Film film = validFilm();
        film.setGenres(List.of(new Genre(1, null), new Genre(999, null)));
        when(genreStorage.findByIds(any())).thenReturn(List.of(new Genre(1, "Комедия")));

        assertThrows(NotFoundException.class, () -> controller.add(film));
    }
}
