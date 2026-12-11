package com.exchange.user.identity;

import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.function.LongPredicate;
import java.util.random.RandomGenerator;
import org.hibernate.FlushMode;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.generator.BeforeExecutionGenerator;
import org.hibernate.generator.EventType;
import org.hibernate.generator.EventTypeSets;

/** Generated before the insert so Hibernate persists: a merge would overwrite whichever customer had the id. */
public class RandomUidGenerator implements BeforeExecutionGenerator {

    static final long LOWEST = 1_000_000_000L;
    static final long HIGHEST = 9_999_999_999L;
    static final int ATTEMPTS = 5;

    private static final SecureRandom RANDOM = new SecureRandom();

    @Override
    public Object generate(SharedSessionContractImplementor session, Object owner, Object currentValue,
                           EventType eventType) {
        return pick(id -> taken(session, id), RANDOM);
    }

    @Override
    public EnumSet<EventType> getEventTypes() {
        return EventTypeSets.INSERT_ONLY;
    }

    static long pick(LongPredicate taken, RandomGenerator random) {
        for (int i = 0; i < ATTEMPTS; i++) {
            long candidate = random.nextLong(LOWEST, HIGHEST + 1);
            if (!taken.test(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("no free customer id after " + ATTEMPTS + " draws");
    }

    /** Manual flush: the lookup must not flush the half-built entity it is choosing an id for. */
    private static boolean taken(SharedSessionContractImplementor session, long id) {
        return !session.createNativeQuery("SELECT 1 FROM user_users WHERE id = :id")
                .setParameter("id", id)
                .setHibernateFlushMode(FlushMode.MANUAL)
                .getResultList()
                .isEmpty();
    }
}
