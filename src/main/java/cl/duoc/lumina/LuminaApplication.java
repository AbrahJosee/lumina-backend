package cl.duoc.lumina;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@OpenAPIDefinition(info = @Info(
        title = "API de Lumina Home",
        description = "Tienda de iluminación: catálogo, usuarios, órdenes y autenticación con JWT.",
        version = "1.0"))
// Agrega el botón "Authorize" en Swagger para pegar el access token.
@SecurityScheme(name = "bearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class LuminaApplication {
    public static void main(String[] args) {
        // Atlas corta a veces el saludo TLS 1.3 de Java ("Received fatal alert: internal_error").
        // Con TLS 1.2 la conexión es estable. Se puede cambiar con -Djdk.tls.client.protocols=...
        if (System.getProperty("jdk.tls.client.protocols") == null) {
            System.setProperty("jdk.tls.client.protocols", "TLSv1.2");
        }
        SpringApplication.run(LuminaApplication.class, args);
    }
}
