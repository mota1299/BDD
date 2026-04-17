package org.example;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {

    static class ShardInfo {
        long shardId;
        String shardName;
        String nodeName;

        public ShardInfo(long shardId, String shardName, String nodeName) {
            this.shardId = shardId;
            this.shardName = shardName;
            this.nodeName = nodeName;
        }
    }

    public static Connection getConnection(String host, int port, String db) throws Exception {
        String url = "jdbc:postgresql://" + host + ":" + port + "/" + db;
        return DriverManager.getConnection(url, "postgres", "postgres");
    }

    public static int getPortByNodeName(String nodeName) {
        return switch (nodeName.toLowerCase()) {
            case "manager" -> 5432;
            case "worker-1" -> 5433;
            case "worker-2" -> 5434;
            default -> throw new IllegalArgumentException("Nodo desconocido: " + nodeName);
        };
    }

    public static List<ShardInfo> getVentaShards() throws Exception {
        List<ShardInfo> shards = new ArrayList<>();

        String sql = """
                SELECT shardid, shard_name, nodename
                FROM citus_shards
                WHERE table_name::text = 'venta'
                ORDER BY shardid
                """;

        try (Connection conn = getConnection("localhost", 5432, "escuela_distribuida");
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            while (rs.next()) {
                shards.add(new ShardInfo(
                        rs.getLong("shardid"),
                        rs.getString("shard_name"),
                        rs.getString("nodename")
                ));
            }
        }

        return shards;
    }

    public static String getNodeByRegion(String region) {
        return switch (region.toLowerCase()) {
            case "norte" -> "worker-1";
            case "sur" -> "worker-2";
            case "centro" -> "manager";
            default -> throw new IllegalArgumentException("Región no válida. Usa norte, sur o centro.");
        };
    }

    public static List<ShardInfo> getShardsPorNodo(List<ShardInfo> shards, String nodeName) {
        List<ShardInfo> resultado = new ArrayList<>();

        for (ShardInfo shard : shards) {
            if (shard.nodeName.equalsIgnoreCase(nodeName)) {
                resultado.add(shard);
            }
        }

        return resultado;
    }

    public static int contarFilasShard(ShardInfo shard) throws Exception {
        int port = getPortByNodeName(shard.nodeName);
        String sql = "SELECT COUNT(*) FROM " + shard.shardName;

        try (Connection conn = getConnection("localhost", port, "escuela_distribuida");
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            if (rs.next()) {
                return rs.getInt(1);
            }
        }

        return 0;
    }

    public static ShardInfo getPrimerShardConDatos(List<ShardInfo> shards) throws Exception {
        for (ShardInfo shard : shards) {
            int filas = contarFilasShard(shard);
            if (filas > 0) {
                return shard;
            }
        }
        return null;
    }

    public static void mostrarContenidoShard(ShardInfo shard) throws Exception {
        int port = getPortByNodeName(shard.nodeName);
        String sql = "SELECT id, sucursal_id, cliente, total, fecha FROM " + shard.shardName + " LIMIT 10";

        try (Connection conn = getConnection("localhost", port, "escuela_distribuida");
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            System.out.println();
            System.out.println("=== SHARD ENCONTRADO ===");
            System.out.println("Shard ID   : " + shard.shardId);
            System.out.println("Shard Name : " + shard.shardName);
            System.out.println("Nodo       : " + shard.nodeName);
            System.out.println("Puerto app : " + port);

            boolean hayDatos = false;

            System.out.println();
            System.out.println("=== DATOS DEL SHARD ===");

            while (rs.next()) {
                hayDatos = true;

                System.out.println(
                        rs.getLong("id") + " | " +
                                rs.getInt("sucursal_id") + " | " +
                                rs.getString("cliente") + " | $" +
                                rs.getBigDecimal("total") + " | " +
                                rs.getTimestamp("fecha")
                );
            }

            if (!hayDatos) {
                System.out.println("El shard existe, pero no devolvió filas.");
            }
        }
    }

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        try {
            System.out.print("Ingresa región (norte/sur/centro): ");
            String region = scanner.nextLine().trim().toLowerCase();

            String nodoBuscado = getNodeByRegion(region);

            System.out.println();
            System.out.println("=== REGIÓN SELECCIONADA: " + region + " ===");
            System.out.println("=== NODO ASOCIADO: " + nodoBuscado + " ===");

            List<ShardInfo> todosLosShards = getVentaShards();

            if (todosLosShards.isEmpty()) {
                System.out.println("No se encontraron shards de la tabla venta.");
                return;
            }

            List<ShardInfo> shardsDelNodo = getShardsPorNodo(todosLosShards, nodoBuscado);

            if (shardsDelNodo.isEmpty()) {
                System.out.println("No se encontraron shards para ese nodo.");
                return;
            }

            System.out.println();
            System.out.println("=== SHARDS DEL NODO ===");
            for (ShardInfo shard : shardsDelNodo) {
                System.out.println(
                        "Shard ID: " + shard.shardId +
                                " | Nombre: " + shard.shardName +
                                " | Nodo: " + shard.nodeName
                );
            }

            ShardInfo shardConDatos = getPrimerShardConDatos(shardsDelNodo);

            if (shardConDatos == null) {
                System.out.println();
                System.out.println("No se encontró ningún shard con datos en ese nodo.");
                return;
            }

            mostrarContenidoShard(shardConDatos);

        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            scanner.close();
        }
    }
}