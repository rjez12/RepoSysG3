-- Datos ilustrativos solo para desarrollo. Ejecutar después de abrir la app una vez (Flyway).
-- Base central en Supabase: deje la línea siguiente (las tablas viven en el esquema reposys).
-- Base local en el esquema public: no hace daño, reposys no existe y se usa public.
SET search_path TO reposys, public;
-- Mismos nombres que crea la aplicación al arrancar (RecursoService), para no duplicar hornos.
INSERT INTO recursos(nombre,tipo) VALUES
 ('Horno 1','HORNO'),('Horno 2','HORNO'),('Mesa de trabajo','MESA_TRABAJO')
ON CONFLICT (nombre) DO NOTHING;

INSERT INTO ingredientes(nombre,unidad,stock_actual,stock_minimo,costo_unitario) VALUES
 ('Harina de trigo','GRAMO',20000,2000,0.025),
 ('Azúcar','GRAMO',12000,1500,0.030),
 ('Mantequilla','GRAMO',7000,1000,0.180),
 ('Huevo','UNIDAD',240,30,6.0000),
 ('Leche','MILILITRO',8000,1000,0.0550),
 ('Cacao en polvo','GRAMO',2500,300,0.2200),
 ('Polvo de hornear','GRAMO',1000,100,0.1200),
 ('Vainilla','MILILITRO',1000,100,0.2500),
 ('Sal','GRAMO',1500,200,0.0150),
 ('Queso crema','GRAMO',4000,500,0.2300),
 ('Fresa','GRAMO',5000,600,0.1600),
 ('Chocolate oscuro','GRAMO',3500,500,0.3100)
ON CONFLICT (nombre) DO NOTHING;

INSERT INTO productos(nombre,descripcion,precio_venta,minutos_preparacion,minutos_horno,unidades_por_horneada) VALUES
 ('Queque de vainilla','Queque clásico de vainilla',480.00,35,45,2),
 ('Queque de chocolate','Queque húmedo de cacao',560.00,40,50,2),
 ('Cheesecake','Cheesecake cremoso',690.00,45,55,1),
 ('Tarta de fresa','Tarta con fresas frescas',520.00,35,35,2),
 ('Galletas de mantequilla','Docena de galletas',260.00,25,15,4),
 ('Brownies','Porción familiar de brownies',390.00,30,30,3)
ON CONFLICT (nombre) DO NOTHING;

INSERT INTO items_receta(producto_id,ingrediente_id,cantidad)
SELECT p.id,i.id,x.cantidad FROM (VALUES
 ('Queque de vainilla','Harina de trigo',300),('Queque de vainilla','Azúcar',220),('Queque de vainilla','Mantequilla',150),('Queque de vainilla','Huevo',3),('Queque de vainilla','Leche',180),('Queque de vainilla','Polvo de hornear',8),('Queque de vainilla','Vainilla',5),
 ('Queque de chocolate','Harina de trigo',260),('Queque de chocolate','Azúcar',240),('Queque de chocolate','Mantequilla',130),('Queque de chocolate','Huevo',3),('Queque de chocolate','Cacao en polvo',55),('Queque de chocolate','Leche',200),('Queque de chocolate','Polvo de hornear',8),
 ('Cheesecake','Queso crema',500),('Cheesecake','Azúcar',180),('Cheesecake','Huevo',3),('Cheesecake','Mantequilla',90),('Cheesecake','Vainilla',4),
 ('Tarta de fresa','Harina de trigo',250),('Tarta de fresa','Mantequilla',120),('Tarta de fresa','Azúcar',160),('Tarta de fresa','Huevo',2),('Tarta de fresa','Fresa',350),
 ('Galletas de mantequilla','Harina de trigo',280),('Galletas de mantequilla','Mantequilla',170),('Galletas de mantequilla','Azúcar',130),('Galletas de mantequilla','Huevo',1),('Galletas de mantequilla','Vainilla',3),('Galletas de mantequilla','Sal',2),
 ('Brownies','Harina de trigo',180),('Brownies','Azúcar',220),('Brownies','Mantequilla',150),('Brownies','Huevo',3),('Brownies','Cacao en polvo',65),('Brownies','Chocolate oscuro',120)
) AS x(producto,ingrediente,cantidad)
JOIN productos p ON p.nombre=x.producto JOIN ingredientes i ON i.nombre=x.ingrediente
ON CONFLICT (producto_id,ingrediente_id) DO NOTHING;

-- clientes no tiene una columna única, así que se evita duplicar comparando el teléfono.
INSERT INTO clientes(nombre,telefono,direccion)
SELECT v.nombre, v.telefono, v.direccion FROM (VALUES
 ('Ana Demo','8888-1001','Managua'),('Carlos Demo','8888-1002','León'),
 ('María Demo','8888-1003','Masaya'),('José Demo','8888-1004','Granada'),
 ('Lucía Demo','8888-1005','Managua')
) AS v(nombre,telefono,direccion)
WHERE NOT EXISTS (SELECT 1 FROM clientes c WHERE c.telefono = v.telefono);

-- Un pedido por estado. El cliente se enlaza por teléfono y cada pedido lleva un producto
-- distinto (por posición en el catálogo). Las fechas son relativas a hoy para que la agenda
-- siempre tenga entregas próximas. Los pedidos confirmados o en producción de este script
-- no tienen tareas de horno: para probar la planificación, registre y confirme uno nuevo.
INSERT INTO pedidos(cliente_id,fecha_registro,fecha_entrega,estado,notas)
SELECT c.id, now(), date_trunc('day', now()) + x.dias * interval '1 day' + interval '10 hours 30 minutes',
       x.estado, 'RepoSys demo ' || x.codigo
FROM (VALUES
 ('8888-1001',2,'PENDIENTE','A'),('8888-1002',3,'CONFIRMADO','B'),
 ('8888-1003',1,'EN_PRODUCCION','C'),('8888-1004',0,'LISTO','D'),
 ('8888-1005',-1,'ENTREGADO','E'),('8888-1001',5,'CANCELADO','F')
) x(telefono,dias,estado,codigo)
JOIN LATERAL (SELECT id FROM clientes WHERE telefono = x.telefono ORDER BY id LIMIT 1) c ON TRUE
WHERE NOT EXISTS (SELECT 1 FROM pedidos p WHERE p.notas = 'RepoSys demo ' || x.codigo);

INSERT INTO detalles_pedido(pedido_id,producto_id,cantidad,precio_unitario,personalizacion)
SELECT p.id, pr.id, 1 + (ascii(right(p.notas,1)) - 65) % 2, pr.precio_venta,
       CASE right(p.notas,1) WHEN 'A' THEN 'Feliz cumpleaños, Ana' END
FROM pedidos p
CROSS JOIN LATERAL (SELECT id, precio_venta FROM productos ORDER BY id
                    OFFSET (ascii(right(p.notas,1)) - 65) % (SELECT count(*) FROM productos) LIMIT 1) pr
WHERE p.notas LIKE 'RepoSys demo %'
AND NOT EXISTS (SELECT 1 FROM detalles_pedido d WHERE d.pedido_id = p.id);

-- Anticipo del 50 % en los activos; los entregados quedan pagados por completo
-- (la aplicación no permite entregar con saldo). Los cancelados no tienen pagos.
INSERT INTO pagos(pedido_id,fecha,monto,metodo,referencia)
SELECT p.id, now(),
       CASE WHEN p.estado = 'ENTREGADO' THEN t.total ELSE round(t.total / 2, 2) END,
       CASE WHEN p.estado = 'ENTREGADO' THEN 'TRANSFERENCIA' ELSE 'EFECTIVO' END,
       'Pago RepoSys demo'
FROM pedidos p
JOIN (SELECT pedido_id, sum(cantidad * precio_unitario) AS total
      FROM detalles_pedido GROUP BY pedido_id) t ON t.pedido_id = p.id
WHERE p.notas LIKE 'RepoSys demo %' AND p.estado <> 'CANCELADO' AND p.estado <> 'PENDIENTE'
AND NOT EXISTS (SELECT 1 FROM pagos pg WHERE pg.pedido_id = p.id AND pg.referencia = 'Pago RepoSys demo');
