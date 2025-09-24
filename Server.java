import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class Server {
    private static Set<String> onlineUsers = new HashSet<>();
    private static Map<String, PrintWriter> clientWriters = new ConcurrentHashMap<>();
    private static Map<String, Set<String>> rooms = new HashMap<>(); // roomName -> members

    public static void main(String[] args) {
        try {
            ServerSocket ss = new ServerSocket(9806);
            System.out.println("Server started on port 9806...");

            while (true) {
                Socket client = ss.accept();
                System.out.println("Client connected: " + client.getInetAddress());

                new ClientHandler(client).start();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static class ClientHandler extends Thread {
        private Socket client;
        private String username;
        private BufferedReader in;
        private PrintWriter out;

        public ClientHandler(Socket socket) {
            this.client = socket;
        }

        public void run() {
            try {
                in = new BufferedReader(new InputStreamReader(client.getInputStream()));
                out = new PrintWriter(client.getOutputStream(), true);

                // Get username from client
                username = in.readLine();
                onlineUsers.add(username);
                clientWriters.put(username, out);

                broadcastUserList();
                // Send the initial room list to the connecting client
                out.println("ROOMS:" + String.join(",", rooms.keySet()));

                // Listen for client messages
                String message;
                while ((message = in.readLine()) != null) {
                    System.out.println("Received from " + username + ": " + message); // Helpful for debugging

                    if (message.startsWith("CREATE_ROOM:")) {
                        String roomName = message.substring(12);
                        rooms.putIfAbsent(roomName, new HashSet<>());
                        rooms.get(roomName).add(username);
                        broadcastRoomList();
                    }
                    else if (message.startsWith("JOIN_ROOM:")) {
                        String roomName = message.substring(10);
                        if (rooms.containsKey(roomName)) {
                            rooms.get(roomName).add(username);
                        }
                    }
                    else if (message.startsWith("DELETE_ROOM:")) {
                        String roomName = message.substring(12);
                        rooms.remove(roomName);
                        broadcastRoomList();
                    }
                    else if (message.trim().equals("GET_ROOMS")) {
                        // Send the current room list ONLY to the client that asked for it.
                        out.println("ROOMS:" + String.join(",", rooms.keySet()));
                    }
                    else if (message.startsWith("ROOM_MSG:")) {
                        // Format: ROOM_MSG:roomName:sender:message
                        String[] parts = message.split(":", 4);
                        if (parts.length == 4) {
                            String roomName = parts[1];
                            String msgText = parts[3];
                            // This will send to ALL room members including the sender
                            broadcastToRoom(roomName, "ROOM_MSG:" + roomName + ":" + username + ":" + msgText);
                        }
                    }
                    else if (message.startsWith("@")) {
                        // Direct message
                        int spaceIndex = message.indexOf(" ");
                        if (spaceIndex > 1) {
                            String targetUser = message.substring(1, spaceIndex);
                            String actualMessage = message.substring(spaceIndex + 1);

                            PrintWriter targetOut = clientWriters.get(targetUser);
                            // Send to the target user if they exist
                            if (targetOut != null) {
                                targetOut.println(username + ": " + actualMessage);
                            }
                            // Also send the message back to the sender so it appears in their chat window
                            out.println(username + ": " + actualMessage);
                        }
                    }
                }
            } catch (IOException e) {
                System.out.println("Client " + username + " disconnected.");
            } finally {
                // Client disconnected
                if (username != null) {
                    onlineUsers.remove(username);
                    clientWriters.remove(username);
                    removeUserFromRooms(username);
                    broadcastUserList();
                }
                try {
                    client.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }

        // Remove user from all rooms if they disconnect
        private void removeUserFromRooms(String user) {
            for (Set<String> members : rooms.values()) {
                members.remove(user);
            }
        }

        // Send updated user list to all clients
        private void broadcastUserList() {
            String userList = "USERS:" + String.join(",", onlineUsers);
            broadcastToAll(userList);
        }

        // Send updated room list to all clients
        private void broadcastRoomList() {
            String roomList = "ROOMS:" + String.join(",", rooms.keySet());
            broadcastToAll(roomList);
        }

        // Broadcast a message to all connected clients
        private void broadcastToAll(String msg) {
            for (PrintWriter writer : clientWriters.values()) {
                writer.println(msg);
            }
        }

        // Broadcast a message only to members of a room
        private void broadcastToRoom(String roomName, String msg) {
            Set<String> members = rooms.get(roomName);
            if (members != null) {
                for (String member : members) {
                    PrintWriter writer = clientWriters.get(member);
                    if (writer != null) {
                        writer.println(msg);
                    }
                }
            }
        }
    }
}