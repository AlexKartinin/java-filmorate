package ru.yandex.practicum.filmorate.storage.film;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.filmorate.model.Film;
import ru.yandex.practicum.filmorate.model.Genre;
import ru.yandex.practicum.filmorate.model.Mpa;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Repository
public class FilmDbStorage implements FilmStorage {

    private static final String FILM_SELECT = "SELECT f.id, f.name, f.description, f.release_date, f.duration, "
            + "m.id AS mpa_id, m.name AS mpa_name "
            + "FROM films AS f "
            + "LEFT JOIN mpa AS m ON f.mpa_id = m.id ";

    private static final RowMapper<Film> FILM_MAPPER = (rs, rowNum) -> {
        Film film = new Film();
        film.setId(rs.getInt("id"));
        film.setName(rs.getString("name"));
        film.setDescription(rs.getString("description"));
        film.setReleaseDate(rs.getDate("release_date").toLocalDate());
        film.setDuration(rs.getInt("duration"));
        film.setGenres(new ArrayList<>());
        film.setLikes(new HashSet<>());
        int mpaId = rs.getInt("mpa_id");
        if (!rs.wasNull()) {
            film.setMpa(new Mpa(mpaId, rs.getString("mpa_name")));
        }
        return film;
    };

    private final JdbcTemplate jdbc;

    public FilmDbStorage(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public Film add(Film film) {
        String sql = "INSERT INTO films (name, description, release_date, duration, mpa_id) VALUES (?, ?, ?, ?, ?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, film.getName());
            statement.setString(2, film.getDescription());
            statement.setDate(3, Date.valueOf(film.getReleaseDate()));
            statement.setInt(4, film.getDuration());
            if (film.getMpa() == null) {
                statement.setNull(5, Types.INTEGER);
            } else {
                statement.setInt(5, film.getMpa().getId());
            }
            return statement;
        }, keyHolder);
        film.setId(Objects.requireNonNull(keyHolder.getKey()).intValue());
        insertGenres(film);
        log.info("Добавлен фильм: {}", film);
        return findById(film.getId()).orElseThrow();
    }

    @Override
    @Transactional
    public Film update(Film film) {
        String sql = "UPDATE films SET name = ?, description = ?, release_date = ?, duration = ?, mpa_id = ? "
                + "WHERE id = ?";
        Integer mpaId = film.getMpa() == null ? null : film.getMpa().getId();
        jdbc.update(
                sql,
                film.getName(),
                film.getDescription(),
                film.getReleaseDate(),
                film.getDuration(),
                mpaId,
                film.getId()
        );
        jdbc.update("DELETE FROM film_genres WHERE film_id = ?", film.getId());
        insertGenres(film);
        log.info("Обновлён фильм: {}", film);
        return findById(film.getId()).orElseThrow();
    }

    @Override
    public void delete(int id) {
        jdbc.update("DELETE FROM films WHERE id = ?", id);
        log.info("Удалён фильм с id={}", id);
    }

    @Override
    public Optional<Film> findById(int id) {
        List<Film> films = queryFilms(FILM_SELECT + "WHERE f.id = ?", id);
        return films.stream().findFirst();
    }

    @Override
    public Collection<Film> findAll() {
        return queryFilms(FILM_SELECT + "ORDER BY f.id");
    }

    @Override
    public List<Film> getPopular(int count) {
        String sql = "SELECT f.id, f.name, f.description, f.release_date, f.duration, "
                + "m.id AS mpa_id, m.name AS mpa_name "
                + "FROM films AS f "
                + "LEFT JOIN mpa AS m ON f.mpa_id = m.id "
                + "LEFT JOIN film_likes AS l ON f.id = l.film_id "
                + "GROUP BY f.id, f.name, f.description, f.release_date, f.duration, m.id, m.name "
                + "ORDER BY COUNT(l.user_id) DESC, f.id "
                + "LIMIT ?";
        return queryFilms(sql, count);
    }

    @Override
    public void addLike(int filmId, int userId) {
        jdbc.update(
                "MERGE INTO film_likes (film_id, user_id) KEY (film_id, user_id) VALUES (?, ?)",
                filmId,
                userId
        );
        log.info("Пользователь id={} поставил лайк фильму id={}", userId, filmId);
    }

    @Override
    public void removeLike(int filmId, int userId) {
        jdbc.update("DELETE FROM film_likes WHERE film_id = ? AND user_id = ?", filmId, userId);
        log.info("Пользователь id={} удалил лайк с фильма id={}", userId, filmId);
    }

    private void insertGenres(Film film) {
        if (film.getGenres() == null || film.getGenres().isEmpty()) {
            return;
        }
        List<Integer> genreIds = film.getGenres().stream()
                .filter(Objects::nonNull)
                .map(Genre::getId)
                .distinct()
                .toList();
        if (genreIds.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(
                "INSERT INTO film_genres (film_id, genre_id) VALUES (?, ?)",
                genreIds,
                genreIds.size(),
                (ps, genreId) -> {
                    ps.setInt(1, film.getId());
                    ps.setInt(2, genreId);
                }
        );
    }

    private List<Film> queryFilms(String sql, Object... args) {
        List<Film> films = jdbc.query(sql, FILM_MAPPER, args);
        attachGenresAndLikes(films);
        return films;
    }

    private void attachGenresAndLikes(List<Film> films) {
        if (films.isEmpty()) {
            return;
        }
        Map<Integer, Film> byId = films.stream()
                .collect(Collectors.toMap(Film::getId, film -> film, (left, right) -> left, LinkedHashMap::new));
        Object[] ids = byId.keySet().toArray();
        String placeholders = byId.keySet().stream().map(id -> "?").collect(Collectors.joining(", "));
        String genreSql = "SELECT fg.film_id, g.id AS genre_id, g.name AS genre_name "
                + "FROM film_genres AS fg "
                + "JOIN genres AS g ON fg.genre_id = g.id "
                + "WHERE fg.film_id IN (" + placeholders + ") "
                + "ORDER BY g.id";
        jdbc.query(genreSql, (rs, rowNum) -> {
            Film film = byId.get(rs.getInt("film_id"));
            film.getGenres().add(new Genre(rs.getInt("genre_id"), rs.getString("genre_name")));
            return null;
        }, ids);
        String likeSql = "SELECT film_id, user_id FROM film_likes WHERE film_id IN (" + placeholders + ")";
        jdbc.query(likeSql, (rs, rowNum) -> {
            Film film = byId.get(rs.getInt("film_id"));
            film.getLikes().add(rs.getInt("user_id"));
            return null;
        }, ids);
    }
}
