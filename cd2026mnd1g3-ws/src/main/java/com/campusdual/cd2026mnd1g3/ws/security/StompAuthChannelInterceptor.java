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

import com.campusdual.cd2026mnd1g3.model.repository.UserRepository;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Autentica las conexiones STOMP con las mismas credenciales Basic que la API REST.
 * El navegador no puede enviar cabeceras en el handshake del WebSocket, así que el
 * handshake es público y la autenticación se exige en el frame CONNECT.
 */
@Component
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BASIC_PREFIX = "Basic ";

    private static final Pattern CLINIC_TOPIC = Pattern.compile("^/topic/(?:alertas|ganaderia)/(\\d+)$");

    private final UserDetailsService userDetailsService;
    private final PasswordEncoder passwordEncoder;
    private final UserRepository userRepository;

    public StompAuthChannelInterceptor(UserDetailsService userDetailsService, PasswordEncoder passwordEncoder,
                                       UserRepository userRepository) {
        this.userDetailsService = userDetailsService;
        this.passwordEncoder = passwordEncoder;
        this.userRepository = userRepository;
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
        if (accessor != null && StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            this.authorizeSubscription(accessor);
            return message;
        }
        if (accessor == null || !StompCommand.CONNECT.equals(accessor.getCommand())) {
            return message;
        }
        UserDetails user = this.authenticate(accessor.getFirstNativeHeader(AUTHORIZATION_HEADER));
        accessor.setUser(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
        return message;
    }

    /** Cada clínica solo puede escuchar sus propios temas de alertas. */
    private void authorizeSubscription(StompHeaderAccessor accessor) {
        // Los temas son de toda la clínica: el ganadero no se suscribe (su portal consulta /api/granja).
        if (accessor.getUser() instanceof UsernamePasswordAuthenticationToken token && token.getAuthorities()
                .stream().anyMatch(a -> "ROLE_FARM_MANAGER".equals(a.getAuthority()))) {
            throw new MessagingException("Suscripción no permitida");
        }
        String destination = accessor.getDestination();
        Matcher matcher = destination == null ? null : CLINIC_TOPIC.matcher(destination);
        if (matcher == null || !matcher.matches()) {
            return;
        }
        Long topicClinic = Long.valueOf(matcher.group(1));
        Long userClinic = accessor.getUser() == null ? null : this.userRepository
                .findByUsername(accessor.getUser().getName())
                .map(user -> user.getClinicaId() == null ? 1L : user.getClinicaId())
                .orElse(null);
        if (!topicClinic.equals(userClinic)) {
            throw new MessagingException("Suscripción no permitida");
        }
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
