package io.github.samitovaekaterina.ilp.users.hibp;

import java.net.http.HttpClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** The HTTP client for Have I Been Pwned, with time limits to connect and to wait for an answer. */
@Configuration
@EnableConfigurationProperties(HibpSettings.class)
public class HibpConfig {

    static final String CLIENT = "hibpClient";

    @Bean(CLIENT)
    RestClient hibpClient(RestClient.Builder builder, HibpSettings settings) {
        // Without the limits a silent service would hold the registration of the user for minutes.
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(settings.connectTimeout())
                .build());
        requestFactory.setReadTimeout(settings.readTimeout());
        return builder.baseUrl(settings.baseUrl())
                .requestFactory(requestFactory)
                .observationConvention(new AddressWithoutTheHash())
                .build();
    }
}
