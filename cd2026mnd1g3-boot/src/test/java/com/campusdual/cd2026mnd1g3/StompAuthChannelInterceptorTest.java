package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.ws.security.StompAuthChannelInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Comprueba que el CONNECT de STOMP solo se acepta con credenciales Basic válidas.
 */
class StompAuthChannelInterceptorTest {
    private final PasswordEncoder encoder = new BCryptPasswordEncoder();
    private final UserDetailsService users = username -> {
        if (!"vet".equals(username)) {
            throw new UsernameNotFoundException(username);
        }
        return User.withUsername("vet").password(this.encoder.encode("secreto")).roles("VETERINARIAN").build();
    };
    private final StompAuthChannelInterceptor interceptor = new StompAuthChannelInterceptor(this.users, this.encoder);

    @Test
    void connectConCredencialesValidasAsociaElUsuario() {
        Message<?> result = this.interceptor.preSend(connect(basic("vet:secreto")), null);
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(result);
        assertNotNull(accessor.getUser());
        assertEquals("vet", accessor.getUser().getName());
    }

    @Test
    void connectSinCredencialesOIncorrectasSeRechaza() {
        assertThrows(MessagingException.class, () -> this.interceptor.preSend(connect(null), null));
        assertThrows(MessagingException.class, () -> this.interceptor.preSend(connect(basic("vet:mala")), null));
        assertThrows(MessagingException.class, () -> this.interceptor.preSend(connect(basic("nadie:secreto")), null));
        assertThrows(MessagingException.class, () -> this.interceptor.preSend(connect("Basic %%%"), null));
    }

    private static String basic(String credentials) {
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private static Message<byte[]> connect(String authorization) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        if (authorization != null) {
            accessor.addNativeHeader("Authorization", authorization);
        }
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
