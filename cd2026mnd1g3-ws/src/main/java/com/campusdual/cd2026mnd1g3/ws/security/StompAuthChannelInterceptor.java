package com.campusdual.cd2026mnd1g3.ws.security;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Autentica las conexiones STOMP con las mismas credenciales Basic que la API REST.
 * El navegador no puede enviar cabeceras en el handshake del WebSocket, así que el
 * handshake es público y la autenticación se exige en el frame CONNECT.
 */
@Component
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BASIC_PREFIX = "Basic ";

    private final UserDetailsService userDetailsService;
    private final PasswordEncoder passwordEncoder;

    public StompAuthChannelInterceptor(UserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
        this.userDetailsService = userDetailsService;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Rechaza el CONNECT sin credenciales válidas y asocia el usuario autenticado a la sesión STOMP.
     *
     * @param message mensaje entrante del cliente
     * @param channel canal de entrada
     * @return el mismo mensaje si se acepta
     * @throws MessagingException si el CONNECT no trae credenciales válidas
     */
    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || !StompCommand.CONNECT.equals(accessor.getCommand())) {
            return message;
        }
        UserDetails user = this.authenticate(accessor.getFirstNativeHeader(AUTHORIZATION_HEADER));
        accessor.setUser(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
        return message;
    }

    /**
     * Valida una cabecera Basic contra los usuarios de base de datos.
     *
     * @param header valor de la cabecera Authorization (puede ser nulo)
     * @return usuario autenticado y activo
     * @throws MessagingException si la cabecera falta, está mal formada o las credenciales no son válidas
     */
    private UserDetails authenticate(String header) {
        if (header == null || !header.startsWith(BASIC_PREFIX)) {
            throw new MessagingException("Credenciales requeridas");
        }
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(header.substring(BASIC_PREFIX.length()).trim()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw new MessagingException("Credenciales mal formadas");
        }
        int separator = decoded.indexOf(':');
        if (separator <= 0) {
            throw new MessagingException("Credenciales mal formadas");
        }
        try {
            UserDetails user = this.userDetailsService.loadUserByUsername(decoded.substring(0, separator));
            if (!user.isEnabled() || !this.passwordEncoder.matches(decoded.substring(separator + 1), user.getPassword())) {
                throw new MessagingException("Credenciales incorrectas");
            }
            return user;
        } catch (UsernameNotFoundException exception) {
            throw new MessagingException("Credenciales incorrectas");
        }
    }
}
