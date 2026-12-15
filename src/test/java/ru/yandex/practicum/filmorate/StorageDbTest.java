package ru.yandex.practicum.filmorate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.context.annotation.Import;
import ru.yandex.practicum.filmorate.model.Film;
import ru.yandex.practicum.filmorate.model.Genre;
import ru.yandex.practicum.filmorate.model.Mpa;
import ru.yandex.practicum.filmorate.model.User;
import ru.yandex.practicum.filmorate.storage.film.FilmDbStorage;
import ru.yandex.practicum.filmorate.storage.genre.GenreDbStorage;
import ru.yandex.practicum.filmorate.storage.mpa.MpaDbStorage;
import ru.yandex.practicum.filmorate.storage.user.UserDbStorage;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

@JdbcTest
@AutoConfigureTestDatabase
@Import({
        UserDbStorage.class,
        FilmDbStorage.class,
        GenreDbStorage.class,
        MpaDbStorage.class
})
class StorageDbTest {

    @Autowired
    private UserDbStorage userStorage;

    @Autowired
    private FilmDbStorage filmStorage;

    @Autowired
    private GenreDbStorage genreStorage;

    @Autowired
    private MpaDbStorage mpaStorage;

    @Test
    void findAllGenresAndMpa() {
        assertThat(genreStorage.findAll())
                .extracting(Genre::getId, Genre::getName)
                .containsExactly(
                        tuple(1, "Комедия"),
                        tuple(2, "Драма"),
                        tuple(3, "Мультфильм"),
                        tuple(4, "Триллер"),
                        tuple(5, "Документальный"),
                        tuple(6, "Боевик")
                );
        assertThat(mpaStorage.findAll())
                .extracting(Mpa::getName)
                .containsExactly("G", "PG", "PG-13", "R", "NC-17");
    }

    @Test
    void findGenreAndMpaById() {
        assertThat(genreStorage.findById(2)).get().extracting(Genre::getName).isEqualTo("Драма");
        assertThat(mpaStorage.findById(3)).get().extracting(Mpa::getName).isEqualTo("PG-13");
        assertThat(genreStorage.findById(999)).isEmpty();
        assertThat(mpaStorage.findById(999)).isEmpty();
        assertThat(genreStorage.findByIds(List.of(3, 1, 999)))
                .extracting(Genre::getId, Genre::getName)
                .containsExactly(tuple(1, "Комедия"), tuple(3, "Мультфильм"));
        assertThat(genreStorage.findByIds(List.of())).isEmpty();
    }

    @Test
    void addAndFindUser() {
        User created = userStorage.add(user("mail@mail.ru", "login"));

        Optional<User> found = userStorage.findById(created.getId());

        assertThat(found).isPresent();
        assertThat(found.get().getEmail()).isEqualTo("mail@mail.ru");
        assertThat(found.get().getLogin()).isEqualTo("login");
        assertThat(found.get().getName()).isEqualTo("login");
        assertThat(found.get().getBirthday()).isEqualTo(LocalDate.of(1990, 1, 1));
        assertThat(found.get().getFriends()).isEmpty();
    }

    @Test
    void updateUserKeepsFriends() {
        User user = userStorage.add(user("mail@mail.ru", "login"));
        User friend = userStorage.add(user("friend@mail.ru", "friend"));
        userStorage.addFriend(user.getId(), friend.getId());

        user.setEmail("new@mail.ru");
        user.setName("New Name");
        user.setLogin("newlogin");
        User updated = userStorage.update(user);

        assertThat(updated.getEmail()).isEqualTo("new@mail.ru");
        assertThat(updated.getName()).isEqualTo("New Name");
        assertThat(updated.getFriends()).containsExactly(friend.getId());
    }

    @Test
    void findAllUsersSortedById() {
        User first = userStorage.add(user("a@mail.ru", "a"));
        User second = userStorage.add(user("b@mail.ru", "b"));

        assertThat(userStorage.findAll())
                .extracting(User::getId)
                .containsExactly(first.getId(), second.getId());
        assertThat(userStorage.findByIds(List.of(second.getId(), first.getId(), 999)))
                .extracting(User::getId)
                .containsExactly(first.getId(), second.getId());
        assertThat(userStorage.findByIds(List.of())).isEmpty();
    }

    @Test
    void deleteUser() {
        User user = userStorage.add(user("mail@mail.ru", "login"));

        userStorage.delete(user.getId());

        assertThat(userStorage.findById(user.getId())).isEmpty();
    }

    @Test
    void friendshipIsOneDirectionalAndIdempotent() {
        User first = userStorage.add(user("a@mail.ru", "a"));
        User second = userStorage.add(user("b@mail.ru", "b"));

        userStorage.addFriend(first.getId(), second.getId());
        userStorage.addFriend(first.getId(), second.getId());

        assertThat(userStorage.findById(first.getId()).orElseThrow().getFriends())
                .containsExactly(second.getId());
        assertThat(userStorage.findById(second.getId()).orElseThrow().getFriends()).isEmpty();

        userStorage.removeFriend(first.getId(), second.getId());
        userStorage.removeFriend(first.getId(), second.getId());

        assertThat(userStorage.findById(first.getId()).orElseThrow().getFriends()).isEmpty();
    }

    @Test
    void addFilmWithGenresAndFindIt() {
        Film film = film("New film");
        film.setMpa(new Mpa(3, null));
        film.setGenres(List.of(new Genre(1, null), new Genre(2, null), new Genre(1, null)));

        Film created = filmStorage.add(film);

        assertThat(created.getMpa()).extracting(Mpa::getId, Mpa::getName).containsExactly(3, "PG-13");
        assertThat(created.getGenres()).extracting(Genre::getId).containsExactly(1, 2);
        assertThat(created.getGenres()).extracting(Genre::getName).containsExactly("Комедия", "Драма");
        assertThat(created.getLikes()).isEmpty();
        assertThat(filmStorage.findById(created.getId())).contains(created);
    }

    @Test
    void filmWithoutGenresAndMpa() {
        Film created = filmStorage.add(film("Plain"));

        assertThat(created.getMpa()).isNull();
        assertThat(created.getGenres()).isEmpty();
        assertThat(filmStorage.findById(9999)).isEmpty();
    }

    @Test
    void updateFilmReplacesGenresAndKeepsLikes() {
        User user = userStorage.add(user("mail@mail.ru", "login"));
        Film created = filmStorage.add(film("Old"));
        filmStorage.addLike(created.getId(), user.getId());
        created.setName("New");
        created.setMpa(new Mpa(5, null));
        created.setGenres(List.of(new Genre(6, null)));

        Film updated = filmStorage.update(created);

        assertThat(updated.getName()).isEqualTo("New");
        assertThat(updated.getMpa().getName()).isEqualTo("NC-17");
        assertThat(updated.getGenres()).extracting(Genre::getName).containsExactly("Боевик");
        assertThat(updated.getLikes()).containsExactly(user.getId());
    }

    @Test
    void findAllFilmsSortedById() {
        Film first = filmStorage.add(film("One"));
        Film second = filmStorage.add(film("Two"));

        assertThat(filmStorage.findAll()).extracting(Film::getId).containsExactly(first.getId(), second.getId());
    }

    @Test
    void deleteFilm() {
        Film film = filmStorage.add(film("To delete"));

        filmStorage.delete(film.getId());

        assertThat(filmStorage.findById(film.getId())).isEmpty();
    }

    @Test
    void likesAndPopularOrder() {
        User first = userStorage.add(user("a@mail.ru", "a"));
        User second = userStorage.add(user("b@mail.ru", "b"));
        User third = userStorage.add(user("c@mail.ru", "c"));
        Film low = filmStorage.add(film("Low"));
        Film high = filmStorage.add(film("High"));
        Film middle = filmStorage.add(film("Middle"));
        filmStorage.addLike(high.getId(), first.getId());
        filmStorage.addLike(high.getId(), second.getId());
        filmStorage.addLike(high.getId(), third.getId());
        filmStorage.addLike(high.getId(), first.getId());
        filmStorage.addLike(middle.getId(), first.getId());
        filmStorage.addLike(middle.getId(), second.getId());
        filmStorage.addLike(low.getId(), first.getId());

        assertThat(filmStorage.getPopular(2)).extracting(Film::getId).containsExactly(high.getId(), middle.getId());
        assertThat(filmStorage.findById(high.getId()).orElseThrow().getLikes()).hasSize(3);

        filmStorage.removeLike(low.getId(), first.getId());
        filmStorage.removeLike(low.getId(), first.getId());

        assertThat(filmStorage.findById(low.getId()).orElseThrow().getLikes()).isEmpty();
        assertThat(filmStorage.getPopular(10)).extracting(Film::getName).startsWith("High", "Middle", "Low");
    }

    private User user(String email, String login) {
        User user = new User();
        user.setEmail(email);
        user.setLogin(login);
        user.setName(login);
        user.setBirthday(LocalDate.of(1990, 1, 1));
        return user;
    }

    private Film film(String name) {
        Film film = new Film();
        film.setName(name);
        film.setDescription("Description");
        film.setReleaseDate(LocalDate.of(2000, 1, 1));
        film.setDuration(100);
        return film;
    }
}
