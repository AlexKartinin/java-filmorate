package ru.yandex.practicum.filmorate.storage.user;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import ru.yandex.practicum.filmorate.model.User;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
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
public class UserDbStorage implements UserStorage {

    private static final RowMapper<User> USER_MAPPER = (rs, rowNum) -> {
        User user = new User();
        user.setId(rs.getInt("id"));
        user.setEmail(rs.getString("email"));
        user.setLogin(rs.getString("login"));
        user.setName(rs.getString("name"));
        user.setBirthday(rs.getDate("birthday").toLocalDate());
        user.setFriends(new HashSet<>());
        return user;
    };

    private final JdbcTemplate jdbc;

    public UserDbStorage(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public User add(User user) {
        String sql = "INSERT INTO users (email, login, name, birthday) VALUES (?, ?, ?, ?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, user.getEmail());
            statement.setString(2, user.getLogin());
            statement.setString(3, user.getName());
            statement.setDate(4, Date.valueOf(user.getBirthday()));
            return statement;
        }, keyHolder);
        user.setId(Objects.requireNonNull(keyHolder.getKey()).intValue());
        user.setFriends(new HashSet<>());
        log.info("Создан пользователь: {}", user);
        return user;
    }

    @Override
    public User update(User user) {
        String sql = "UPDATE users SET email = ?, login = ?, name = ?, birthday = ? WHERE id = ?";
        jdbc.update(sql, user.getEmail(), user.getLogin(), user.getName(), user.getBirthday(), user.getId());
        log.info("Обновлён пользователь: {}", user);
        return findById(user.getId()).orElseThrow();
    }

    @Override
    public void delete(int id) {
        jdbc.update("DELETE FROM users WHERE id = ?", id);
        log.info("Удалён пользователь с id={}", id);
    }

    @Override
    public Optional<User> findById(int id) {
        List<User> users = jdbc.query(
                "SELECT id, email, login, name, birthday FROM users WHERE id = ?",
                USER_MAPPER,
                id
        );
        if (users.isEmpty()) {
            return Optional.empty();
        }
        attachFriends(users);
        return Optional.of(users.get(0));
    }

    @Override
    public List<User> findByIds(Collection<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        String placeholders = ids.stream().map(id -> "?").collect(Collectors.joining(", "));
        String sql = "SELECT id, email, login, name, birthday FROM users WHERE id IN (" + placeholders + ") ORDER BY id";
        List<User> users = jdbc.query(sql, USER_MAPPER, ids.toArray());
        attachFriends(users);
        return users;
    }

    @Override
    public Collection<User> findAll() {
        List<User> users = jdbc.query(
                "SELECT id, email, login, name, birthday FROM users ORDER BY id",
                USER_MAPPER
        );
        attachFriends(users);
        return users;
    }

    @Override
    public void addFriend(int userId, int friendId) {
        jdbc.update(
                "MERGE INTO friendship (user_id, friend_id) KEY (user_id, friend_id) VALUES (?, ?)",
                userId,
                friendId
        );
        log.info("Пользователь id={} добавил в друзья id={}", userId, friendId);
    }

    @Override
    public void removeFriend(int userId, int friendId) {
        jdbc.update("DELETE FROM friendship WHERE user_id = ? AND friend_id = ?", userId, friendId);
        log.info("Пользователь id={} удалил из друзей id={}", userId, friendId);
    }

    private void attachFriends(List<User> users) {
        if (users.isEmpty()) {
            return;
        }
        Map<Integer, User> byId = users.stream()
                .collect(Collectors.toMap(User::getId, user -> user, (left, right) -> left, LinkedHashMap::new));
        String placeholders = byId.keySet().stream().map(id -> "?").collect(Collectors.joining(", "));
        String sql = "SELECT user_id, friend_id FROM friendship WHERE user_id IN (" + placeholders + ") "
                + "ORDER BY friend_id";
        jdbc.query(sql, (rs, rowNum) -> {
            User user = byId.get(rs.getInt("user_id"));
            user.getFriends().add(rs.getInt("friend_id"));
            return null;
        }, byId.keySet().toArray());
    }
}
