# Lumina Home – Backend

API REST de la tienda Lumina Home, hecha con Spring Boot 4 y MongoDB Atlas. La consume el frontend en React ([mi-app-react](https://github.com/AbrahJosee/Evaluacion-1-Web)).

## Requisitos

- JDK 17 o superior
- Una base de MongoDB Atlas (o MongoDB local)
- Maven no hace falta: el proyecto trae Maven Wrapper (`mvnw.cmd`)

## Configuración

Las credenciales no van en el repositorio. Copia `.env.example` como `.env` en la raíz del proyecto y completa:

```properties
MONGODB_URI=mongodb+srv://<usuario>:<password>@<cluster>.mongodb.net/lumina?retryWrites=true&w=majority
JWT_SECRET=<al menos 32 caracteres al azar>
```

Spring lee ese archivo con `spring.config.import=optional:file:.env[.properties]` (en `application.properties`). El `.env` está en `.gitignore`.

## Ejecutar

```powershell
.\mvnw.cmd spring-boot:run
```

La API queda en http://localhost:8081. La primera vez que arranca, `CargaDatos` llena las colecciones vacías con los JSON de `src/main/resources/data` (categorías, productos y usuarios, con las contraseñas encriptadas con BCrypt).

Usuarios de prueba:

| Perfil | Correo | Contraseña |
| --- | --- | --- |
| administrador | ab.herreraa@duoc.cl | admin123 |
| vendedor | matias.reyes@luminahome.cl | vendedor123 |
| cliente | camila.ibanez@gmail.com | cliente123 |

## Swagger

Con el backend corriendo, abre http://localhost:8081/swagger-ui.html.

Para probar los endpoints protegidos:
1. Ejecuta `POST /api/v1/auth/login` con un usuario de prueba.
2. Copia el `accessToken` de la respuesta.
3. Pulsa **Authorize** (arriba a la derecha), pega el token y confirma.

## Estructura

```
cl.duoc.lumina
├── model         Documentos de MongoDB: Producto, Categoria, Usuario, Orden
├── repository    Interfaces MongoRepository (Spring Data arma las consultas)
├── service       Lógica de negocio y validaciones
├── controller    Endpoints REST documentados con anotaciones de Swagger
├── security      JWT: generación y verificación de tokens, filtro y reglas por rol
└── config        Carga inicial de datos
```

## Endpoints

Todas las rutas están versionadas bajo `/api/v1`.

| Método | Ruta | Acceso |
| --- | --- | --- |
| POST | `/api/v1/auth/login` | Público |
| POST | `/api/v1/auth/registro` | Público (crea clientes) |
| POST | `/api/v1/auth/refresh` | Público (requiere refresh token) |
| POST | `/api/v1/auth/logout` | Con sesión |
| GET | `/api/v1/auth/yo` | Con sesión |
| GET | `/api/v1/productos`, `/api/v1/productos/{codigo}` | Público |
| POST, PUT, DELETE | `/api/v1/productos/**` | Administrador |
| GET | `/api/v1/categorias` | Público |
| POST, PUT, DELETE | `/api/v1/categorias/**` | Administrador |
| GET, POST, PUT, DELETE | `/api/v1/usuarios/**` | Administrador |
| POST | `/api/v1/ordenes` | Con sesión |
| GET | `/api/v1/ordenes/mias` | Con sesión |
| GET | `/api/v1/ordenes`, `/api/v1/ordenes/{id}` | Administrador, vendedor |
| PUT | `/api/v1/ordenes/{id}/estado` | Administrador |

Roles (según el enunciado): el **administrador** tiene acceso total; el **vendedor** solo ve productos y órdenes (lista y detalle); el **cliente** solo usa la tienda. Las reglas de acceso están todas en `SeguridadConfig`.

## CORS

El frontend corre en otro origen, así que la API declara qué orígenes pueden llamarla. Por defecto acepta `http://localhost:5173` (Vite) y `http://localhost:3000`. Para cambiarlo, agrega al `.env`:

```properties
CORS_ORIGENES=http://localhost:5173,https://mi-front.vercel.app
```

## Lógica de negocio

- **Compra (`OrdenesService`)**: el frontend manda solo código y cantidad. El servidor toma nombre y precio de la base y calcula el total, así el precio no se puede manipular desde el navegador. Cada orden guarda el nombre y precio del momento de la compra.
- **Stock sin sobreventa**: el descuento es una sola operación en MongoDB ("resta solo si el stock alcanza"), por lo que dos compras simultáneas del último producto no pueden pasar ambas. Si un producto del carrito no alcanza, se devuelve lo ya descontado: el carrito se compra completo o no se compra.
- **Estados de una orden**: `pendiente → enviada → entregada`; se puede cancelar desde `pendiente` o `enviada`. `entregada` y `cancelada` son finales. Cancelar devuelve el stock.
- **Categorías**: no se puede eliminar una categoría que tiene productos.
- **Usuarios**: el correo y el RUN no se repiten (al crear y al editar); un administrador no puede eliminarse ni cambiar su propio perfil; si cambia el correo o el perfil de un usuario, su refresh token se invalida. El registro público solo acepta correos @duoc.cl, @profesor.duoc.cl y @gmail.com, y siempre crea clientes.

## Tests

```powershell
.\mvnw.cmd test
```

41 tests unitarios (JUnit 5 + Mockito + AssertJ) sobre la lógica de negocio y JWT, sin necesidad de base de datos:

| Clase | Qué prueba |
| --- | --- |
| `OrdenesServiceTest` | Carrito vacío o inválido, total calculado en el servidor, stock insuficiente con devolución, transiciones de estado, cancelación |
| `UsuariosServiceTest` | Correo/RUN repetidos, contraseña encriptada, no cambiar el propio perfil, invalidar refresh al cambiar perfil, no eliminarse a sí mismo |
| `AuthServiceTest` | Login correcto/incorrecto, rotación del refresh token, access token no sirve como refresh, logout, reglas del registro |
| `JwtServiceTest` | Secreto mínimo, contenido del token, firma alterada, otra clave, token vencido |
| `CatalogoServiceTest` | Código repetido, categoría inexistente, código de la URL manda, categoría con productos |

## ¿Por qué MongoDB?

El catálogo y las órdenes se leen casi siempre completos: una orden con sus ítems, un producto con su categoría. En MongoDB la orden guarda sus ítems embebidos (lo que en un modelo relacional serían BOLETA + DETALLE_BOLETA), con el precio congelado al momento de la compra, y se lee en una sola consulta sin JOIN. La integridad que en SQL darían las llaves foráneas se valida en los servicios: un producto no puede apuntar a una categoría inexistente y una categoría con productos no se puede borrar.

## Autenticación con JWT

1. `POST /api/v1/auth/login` revisa la contraseña con BCrypt y devuelve:
   - un **access token** que dura 15 minutos, con el correo y el rol del usuario;
   - un **refresh token** que dura 7 días y solo sirve para renovar.
2. El frontend manda el access token en cada petición: `Authorization: Bearer <token>`.
3. `FiltroJwt` verifica la firma y la expiración. Si es válido, deja al usuario autenticado con su rol (`ROLE_ADMINISTRADOR`, `ROLE_VENDEDOR` o `ROLE_CLIENTE`) y `SeguridadConfig` decide si puede entrar. Sin token o con token vencido responde **401**; con un rol sin permiso, **403**.
4. Cuando el access token vence, el frontend llama a `POST /api/v1/auth/refresh`. El refresh token tiene un id que se guarda en el usuario: al renovar se cambia por uno nuevo (rotación), y al cerrar sesión se borra. Por eso un refresh token ya usado o de una sesión cerrada no sirve.

Los tokens se firman con HMAC-SHA usando `JWT_SECRET`, que solo existe en el servidor. JJWT elige el algoritmo según el largo de la clave (con una clave de 64 bytes usa HS512).

## Errores

Los errores se responden en formato ProblemDetail, por ejemplo:

```json
{ "status": 409, "title": "Conflict", "detail": "Stock insuficiente de Araña Moderna Cristal Line (quedan 3)" }
```
