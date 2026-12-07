package io.github.samitovaekaterina.ilp.common.security;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.MapSession;

/**
 * The session store on a stand-in held in memory: for fast tests, without a database. Like the real store it hands
 * out copies: a change of a session is kept only when the session is saved.
 */
public final class TestSessions implements FindByIndexNameSessionRepository<MapSession> {

    private final Map<String, MapSession> sessions = new LinkedHashMap<>();

    /** A session as a sign-in of the user with this number leaves it; returns the id of the session. */
    public String sessionOf(long userId) {
        SignedInUser user = new SignedInUser(userId, "user" + userId + "@example.com", Set.of(Role.LEARNER));
        MapSession session = createSession();
        session.setAttribute(PRINCIPAL_NAME_INDEX_NAME, user.getName());
        save(session);
        return session.getId();
    }

    /** The ids of the sessions that are still open, in the order they were opened. */
    public List<String> open() {
        return List.copyOf(sessions.keySet());
    }

    @Override
    public MapSession createSession() {
        return new MapSession();
    }

    @Override
    public void save(MapSession session) {
        sessions.put(session.getId(), new MapSession(session));
    }

    @Override
    public MapSession findById(String id) {
        MapSession kept = sessions.get(id);
        return kept == null ? null : new MapSession(kept);
    }

    @Override
    public void deleteById(String id) {
        sessions.remove(id);
    }

    @Override
    public Map<String, MapSession> findByIndexNameAndIndexValue(String indexName, String indexValue) {
        Map<String, MapSession> found = new LinkedHashMap<>();
        sessions.forEach((id, session) -> {
            if (indexValue.equals(session.getAttribute(indexName))) {
                found.put(id, new MapSession(session));
            }
        });
        return found;
    }
}
