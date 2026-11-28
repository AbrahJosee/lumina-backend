package cl.duoc.lumina.security;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
public class SeguridadConfig {

    // Todas las reglas de acceso por rol están aquí. Se revisan en orden: gana la primera que calce.
    // Roles según el enunciado:
    //   administrador -> acceso total
    //   vendedor      -> solo VER productos y órdenes (lista y detalle)
    //   cliente       -> solo la tienda (catálogo, comprar y ver sus órdenes)
    @Bean
    SecurityFilterChain filtros(HttpSecurity http, FiltroJwt filtroJwt) throws Exception {
        http
                // El frontend (React) corre en otro origen: CORS se configura en corsConfigurationSource().
                .cors(Customizer.withDefaults())
                // Sin cookies de sesión (el token va en un header), CSRF no aplica.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Sin token válido se responde 401, que el frontend usa para renovar el token.
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/error").permitAll()
                        .requestMatchers("/api/v1/auth/login", "/api/v1/auth/registro", "/api/v1/auth/refresh").permitAll()
                        // Catálogo: cualquiera lo ve; solo el administrador lo modifica.
                        .requestMatchers(HttpMethod.GET, "/api/v1/productos/**", "/api/v1/categorias/**").permitAll()
                        .requestMatchers("/api/v1/productos/**", "/api/v1/categorias/**").hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/v1/usuarios/**").hasRole("ADMINISTRADOR")
                        // Órdenes: cualquier usuario con sesión compra y ve las suyas.
                        .requestMatchers(HttpMethod.POST, "/api/v1/ordenes").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/ordenes/mias").authenticated()
                        // Vendedor y administrador ven la lista y el detalle; cambiar el estado es solo del administrador.
                        .requestMatchers(HttpMethod.GET, "/api/v1/ordenes", "/api/v1/ordenes/*").hasAnyRole("ADMINISTRADOR", "VENDEDOR")
                        .requestMatchers("/api/v1/ordenes/**").hasRole("ADMINISTRADOR")
                        .anyRequest().authenticated())
                .addFilterBefore(filtroJwt, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    // Orígenes del frontend autorizados a llamar a la API (propiedad cors.origenes, separados por coma).
    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${cors.origenes}") List<String> origenes) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origenes);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        // El navegador guarda el resultado del preflight 1 hora: menos peticiones OPTIONS.
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource fuente = new UrlBasedCorsConfigurationSource();
        fuente.registerCorsConfiguration("/api/**", config);
        return fuente;
    }

    // BCrypt guarda un hash con sal: aunque alguien lea la base, no ve las contraseñas.
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
