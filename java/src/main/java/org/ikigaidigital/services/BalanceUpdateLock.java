package org.ikigaidigital.services;

import java.util.function.Supplier;

public interface BalanceUpdateLock {

    <T> T runExclusively(Supplier<T> work);
}
