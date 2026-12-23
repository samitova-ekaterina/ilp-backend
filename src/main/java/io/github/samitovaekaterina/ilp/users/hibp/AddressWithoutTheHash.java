package io.github.samitovaekaterina.ilp.users.hibp;

import io.micrometer.common.KeyValue;
import org.springframework.http.client.observation.ClientHttpObservationDocumentation.LowCardinalityKeyNames;
import org.springframework.http.client.observation.ClientRequestObservationContext;
import org.springframework.http.client.observation.DefaultClientRequestObservationConvention;

/** Keeps the start of a password hash out of the metrics, which are sent to an outside service. */
class AddressWithoutTheHash extends DefaultClientRequestObservationConvention {

    static final String ADDRESS = "/range/{start of the hash}";

    @Override
    protected KeyValue uri(ClientRequestObservationContext context) {
        return KeyValue.of(LowCardinalityKeyNames.URI, ADDRESS);
    }
}
