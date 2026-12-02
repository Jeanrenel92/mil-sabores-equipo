# Mil Sabores · Backend

API REST de la pastelería Mil Sabores: catálogo, categorías, usuarios, pedidos y autenticación con JWT.
Es el backend del frontend React [`mil-sabores`](https://github.com/Jeanrenel92/mil-sabores).

| Pieza | Versión |
| --- | --- |
| Java | 21 (LTS) |
| Spring Boot | 4.2.0 (Spring Framework 7, Spring Security 7, Hibernate 7) |
| Base de datos | MySQL 8.4 (perfil `mysql`) · H2 en memoria (perfil `h2` y tests) |
| Documentación | springdoc-openapi 3.2.1 (Swagger UI) |
| Build | Maven Wrapper (no hace falta instalar Maven) |

## Puesta en marcha

### Opción A: sin MySQL (la más rápida)

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=h2      # Windows: mvnw.cmd ...
```

Los datos viven en memoria y se pierden al reiniciar.

### Opción B: con MySQL (la que pide la evaluación)

1. Levanta MySQL con Docker Desktop abierto: `docker compose up -d`
   (o usa tu propio MySQL y ajusta `DB_URL`, `DB_USER` y `DB_PASSWORD`).
2. Define una clave JWT de al menos 32 caracteres (si no, se genera una aleatoria en cada arranque):
   ```bash
   export JWT_SECRET="una-clave-larga-de-al-menos-32-caracteres"      # PowerShell: $env:JWT_SECRET="..."
   ```
3. Arranca la API: `./mvnw spring-boot:run`

Al primer arranque se crean las tablas y se cargan las 8 categorías, los 16 productos del frontend y una cuenta administradora:

- Correo: `admin@duoc.cl`
- Contraseña: `admin123` (cámbiala con `ADMIN_PASSWORD` o desde `PUT /api/usuarios/{id}`)

### URLs

| Qué | URL |
| --- | --- |
| API | http://localhost:8080/api |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |
| Salud | http://localhost:8080/actuator/health |

En Swagger: ejecuta `POST /api/auth/login`, copia el `accessToken` y pégalo en **Authorize**.

### Variables de entorno

Ver [.env.example](.env.example). Ninguna clave se sube al repositorio.

| Variable | Por defecto | Uso |
| --- | --- | --- |
| `JWT_SECRET` | aleatoria | Clave HMAC de los JWT (32+ caracteres) |
| `DB_URL` / `DB_USER` / `DB_PASSWORD` | MySQL local `milsabores` | Conexión a MySQL |
| `CORS_ORIGINS` | `http://localhost:5173,http://localhost:4173` | Orígenes del frontend |
| `COOKIE_SECURE` | `false` | `true` en producción con HTTPS |
| `ADMIN_CORREO` / `ADMIN_PASSWORD` | `admin@duoc.cl` / `admin123` | Admin inicial |
| `PORT` | `8080` | Puerto HTTP |

## Modelo de datos

| Tabla | Contenido | Relaciones |
| --- | --- | --- |
| `usuario` | RUN, nombre, apellidos, correo, hash BCrypt, fecha de nacimiento, región, comuna, dirección, rol | RUN y correo únicos |
| `categoria` | nombre | nombre único |
| `producto` | código (PK), nombre, descripción, precio CLP, imagen, activo | N:1 categoría |
| `pedido` | fecha, subtotal, descuento, total, estado | N:1 usuario |
| `detalle_pedido` | cantidad, precio unitario al momento de la compra | N:1 pedido, N:1 producto |
| `refresh_token` | hash SHA-256 del token, vencimiento, revocado | N:1 usuario |

## Endpoints

| Método | Ruta | Acceso | Descripción |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | Público | Registra un CLIENTE |
| POST | `/api/auth/login` | Público | Access token + cookie de refresh |
| POST | `/api/auth/refresh` | Cookie | Nuevo access token; rota la cookie |
| POST | `/api/auth/logout` | Cookie | Revoca el refresh y borra la cookie |
| GET | `/api/auth/me` | Sesión | Usuario de la sesión |
| GET | `/api/productos?q=&categoriaId=&incluirInactivos=` | Público (inactivos: ADMIN) | Catálogo |
| GET | `/api/productos/{codigo}` | Público | Detalle |
| POST · PUT · DELETE | `/api/productos[/{codigo}]` | ADMIN | CRUD (un producto con pedidos se desactiva) |
| GET | `/api/categorias[/{id}]` | Público | Categorías |
| POST · PUT · DELETE | `/api/categorias[/{id}]` | ADMIN | CRUD (no borra si tiene productos) |
| GET · POST | `/api/usuarios?q=` | ADMIN | Listar y crear usuarios |
| GET · PUT · DELETE | `/api/usuarios/{id}` | ADMIN | Ver, editar y eliminar |
| GET · PUT | `/api/usuarios/me` | Sesión | Perfil propio |
| POST | `/api/pedidos` | Sesión | Crea un pedido desde el carrito |
| GET | `/api/pedidos/mios` | Sesión | Mis pedidos |
| GET | `/api/pedidos/{id}` | Dueño o ADMIN | Detalle |
| GET | `/api/pedidos?estado=` | ADMIN | Todos los pedidos |
| PATCH | `/api/pedidos/{id}/estado` | ADMIN | Cambia el estado |
| DELETE | `/api/pedidos/{id}` | ADMIN | Cancela un pedido pendiente |

Errores siempre con el mismo formato:

```json
{ "status": 400, "mensaje": "Hay datos inválidos en la solicitud.", "errores": { "run": "El RUN no es válido." }, "timestamp": "..." }
```

Códigos: `400` validación · `401` sin sesión o token inválido · `403` rol insuficiente · `404` no existe · `409` duplicado o regla de negocio.

## Reglas de negocio

- **Usuarios:** RUN con dígito verificador (módulo 11) guardado sin puntos ni guion; correo `@duoc.cl`, `@profesor.duoc.cl` o `@gmail.com`; contraseña de 4 a 10 caracteres sin espacios en los extremos, guardada con BCrypt; RUN y correo únicos; la comuna debe pertenecer a la región.
- **Administradores:** nadie puede eliminarse ni quitarse el rol a sí mismo, y siempre queda al menos un ADMIN.
- **Productos:** código único en mayúsculas e inmutable, precio entero mayor que 0, categoría existente. Si un producto ya está en pedidos, `DELETE` lo desactiva en vez de borrarlo.
- **Pedidos:** el cliente solo envía códigos y cantidades (1 a 99); el servidor toma los precios de la base, suma cantidades repetidas y calcula subtotal, descuento y total. El primer pedido no cancelado tiene **10 % de descuento** (la promesa del sitio). Estados: `PENDIENTE → PAGADO → ENTREGADO` o `PENDIENTE → CANCELADO`.

## Seguridad

1. **Login:** se verifica la contraseña con BCrypt y se emite un **access token JWT HS256 de 15 minutos** (`sub` = id, claim `rol`), firmado con `JWT_SECRET`.
2. **Refresh token:** valor aleatorio de 256 bits, válido 7 días, en una cookie `HttpOnly`, `SameSite=Strict`, `Path=/api/auth`. En la base solo se guarda su hash SHA-256.
3. **Cada petición:** Spring Security (OAuth2 Resource Server) valida firma, vencimiento y emisor del JWT y convierte `rol` en `ROLE_ADMIN` / `ROLE_CLIENTE`. Las reglas están por ruta (`SecurityConfig`) y por método (`@PreAuthorize`).
4. **Renovación con rotación:** `/api/auth/refresh` revoca el refresh usado y entrega uno nuevo. Si alguien reutiliza uno ya revocado (posible robo), se revocan todas las sesiones del usuario.
5. **Logout:** revoca el refresh y borra la cookie.

## Conectar el frontend

Recomendado: que Vite reenvíe `/api` al backend. Así frontend y backend comparten origen y la cookie funciona sin problemas:

```ts
// vite.config.ts del frontend
server: { proxy: { '/api': 'http://localhost:8080' } }
```

Flujo de sesión en el frontend:

- Guardar el `accessToken` **en memoria** (React Context), no en `localStorage`.
- Enviar `Authorization: Bearer <accessToken>` en cada petición protegida.
- Al cargar la página, llamar a `POST /api/auth/refresh` (con `credentials: 'include'`) para recuperar la sesión.
- Ante un `401`, renovar una vez con `/api/auth/refresh` y repetir la petición; si falla, cerrar sesión.

## Tests

```bash
./mvnw test
```

48 tests (JUnit 5 + MockMvc + H2): registro y validaciones, login, rotación y reutilización de refresh tokens, logout, 401/403 por rol, CRUD de productos, categorías y usuarios, cálculo de pedidos y descuento, transiciones de estado y documentación Swagger.

## Estructura

```
src/main/java/cl/milsabores/api/
  auth/        login, refresh, logout, tokens
  usuario/     usuarios y perfil
  categoria/   categorías
  producto/    catálogo
  pedido/      pedidos, detalle y estados
  config/      seguridad, JWT, CORS, Swagger, datos iniciales
  common/      errores y validaciones (RUN, correo, regiones)
```
