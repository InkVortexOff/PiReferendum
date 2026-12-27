package pi6.f1xal.ru;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

 
                              
  
                                                                     
                                                                        
                                                                     
 
public final class VoteStorage {

    private final JavaPlugin plugin;
    private final File file;
    private Connection connection;

    public VoteStorage(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "votes.db");
        connect();
        createTable();
    }

    private synchronized void connect() {
        try {
            Class.forName("org.sqlite.JDBC");
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("Не удалось создать папку плагина");
            }
            connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA busy_timeout=3000");
                st.execute("PRAGMA synchronous=NORMAL");
            }
        } catch (Exception ex) {
            connection = null;
            plugin.getLogger().severe("Не удалось подключить SQLite для голосов: " + ex.getMessage());
        }
    }

    private void createTable() {
        if (connection == null) {
            return;
        }
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS votes ("
                    + "voter_uuid TEXT PRIMARY KEY, "
                    + "voter_name TEXT, "
                    + "candidate TEXT NOT NULL)");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS voted_ips ("
                    + "ip TEXT PRIMARY KEY)");
        } catch (SQLException ex) {
            plugin.getLogger().severe("Не удалось создать таблицы голосов: " + ex.getMessage());
        }
    }

                                                                         
    public void saveVote(UUID uuid, String name, String candidate) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO votes(voter_uuid, voter_name, candidate) VALUES(?, ?, ?) "
                        + "ON CONFLICT(voter_uuid) DO UPDATE SET candidate = excluded.candidate, "
                        + "voter_name = excluded.voter_name")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setString(3, candidate);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Не удалось сохранить голос: " + ex.getMessage());
        }
    }

                                               
    public Map<UUID, String> allVotes() {
        Map<UUID, String> result = new HashMap<>();
        if (connection == null) {
            return result;
        }
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT voter_uuid, candidate FROM votes")) {
            while (rs.next()) {
                try {
                    result.put(UUID.fromString(rs.getString("voter_uuid")), rs.getString("candidate"));
                } catch (IllegalArgumentException ignored) {
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Не удалось прочитать голоса игроков: " + ex.getMessage());
        }
        return result;
    }

                                     
    public String getVote(UUID uuid) {
        if (connection == null) {
            return null;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT candidate FROM votes WHERE voter_uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("candidate");
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Не удалось прочитать голос: " + ex.getMessage());
        }
        return null;
    }

                                     
    public Map<String, Integer> tally() {
        Map<String, Integer> result = new HashMap<>();
        if (connection == null) {
            return result;
        }
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT candidate, COUNT(*) AS c FROM votes GROUP BY candidate")) {
            while (rs.next()) {
                result.put(rs.getString("candidate"), rs.getInt("c"));
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Не удалось подсчитать голоса: " + ex.getMessage());
        }
        return result;
    }

                                    
    public Set<String> votedIps() {
        Set<String> result = new HashSet<>();
        if (connection == null) {
            return result;
        }
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT ip FROM voted_ips")) {
            while (rs.next()) {
                result.add(rs.getString("ip"));
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Не удалось прочитать IP: " + ex.getMessage());
        }
        return result;
    }

    public void saveIp(String ip) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR IGNORE INTO voted_ips(ip) VALUES(?)")) {
            ps.setString(1, ip);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Не удалось сохранить IP: " + ex.getMessage());
        }
    }

                                                      
    public int uniqueVoters() {
        if (connection == null) {
            return 0;
        }
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM votes")) {
            if (rs.next()) {
                return rs.getInt(1);
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Не удалось посчитать участников: " + ex.getMessage());
        }
        return 0;
    }

                                                                 
    public void clearVotes() {
        if (connection == null) {
            return;
        }
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("DELETE FROM votes");
            st.executeUpdate("DELETE FROM voted_ips");
        } catch (SQLException ex) {
            plugin.getLogger().severe("Не удалось очистить голоса: " + ex.getMessage());
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
            }
            connection = null;
        }
    }
}