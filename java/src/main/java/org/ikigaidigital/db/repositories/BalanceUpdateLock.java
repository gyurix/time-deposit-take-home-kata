package org.ikigaidigital.db.repositories;

import java.util.function.Supplier;

public interface BalanceUpdateLock {

    <T> T runExclusively(Supplier<T> work);
}
