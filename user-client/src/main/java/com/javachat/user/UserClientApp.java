package com.javachat.user;

import com.javachat.shared.dto.AuthDtos.PresenceChangedEvent;
import com.javachat.shared.dto.ChatDtos.MessageSendRequest;
import com.javachat.shared.dto.ChatDtos.ConversationReadEvent;
import com.javachat.shared.dto.FriendDtos.FriendListResponse;
import com.javachat.shared.dto.FriendDtos.FriendRequestDecision;
import com.javachat.shared.json.ProtocolJson;
import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.User;
import com.javachat.shared.protocol.MessageType;
import com.javachat.user.mock.MockChatStore;
import com.javachat.user.net.LiveApiClient;
import com.javachat.user.net.SocketApiClient;
import com.javachat.user.ui.chat.MainFrame;
import com.javachat.user.ui.auth.LoginFrame;
import com.javachat.user.auth.GoogleOAuthFlow;
import com.javachat.user.ui.EChatDialog;

import javax.swing.JOptionPane;
import com.javachat.user.ui.groups.GroupPinDialog;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public final class UserClientApp {
    private static final String LAUNCH_ID = java.util.UUID.randomUUID().toString();
    private static final String OPENED_AT = Instant.now().toString();
    private UserClientApp() { }

    public static void main(String[] args) {
        CompletableFuture.runAsync(() -> {
            try {
                new LiveApiClient().post("/api/app-launch", launchData());
            } catch (java.io.IOException error) {
                System.err.println("Không ghi được lần mở ứng dụng.");
            }
        });
        SwingUtilities.invokeLater(UserClientApp::showLogin);
    }

    private static Map<String, Object> launchData() {
        return Map.of("launchId", LAUNCH_ID, "openedAt", OPENED_AT);
    }

    private static void showLogin() {
        AtomicReference<LiveApiClient> authenticatedApi = new AtomicReference<>();
        LoginFrame login = new LoginFrame(() -> {
            MainFrame frame = new MainFrame();
            LiveApiClient api = authenticatedApi.get();
            frame.setOnlineUserIds(api.onlineFriendIdsAtLogin());
            frame.setLogoutListener(() -> logout(frame, api));
            frame.setPasswordChangeListener(request -> changePassword(frame, api, request));
            frame.setVisible(true);
            loadLive(frame, api);
        }, (loginName, password) -> {
            LiveApiClient api = new LiveApiClient();
            api.login(loginName, password);
            authenticatedApi.set(api);
            CompletableFuture.runAsync(() -> {
                try {
                    api.post("/api/auth/app-open", launchData());
                } catch (java.io.IOException error) {
                    System.err.println("Không ghi được lần mở ứng dụng.");
                }
            });
        }, () -> {
            LiveApiClient api = new LiveApiClient();
            api.loginWithGoogle(GoogleOAuthFlow.authorize());
            authenticatedApi.set(api);
            CompletableFuture.runAsync(() -> {
                try {
                    api.post("/api/auth/app-open", launchData());
                } catch (java.io.IOException error) {
                    System.err.println("Không ghi được lần mở ứng dụng.");
                }
            });
        }, email -> {
            new LiveApiClient().post("/api/auth/register/send-otp", Map.of("email", email));
        }, (displayName, email, password, otp) -> {
            var result = new LiveApiClient().post("/api/auth/register", Map.of(
                    "displayName", displayName, "email", email, "password", password, "otp", otp));
            return ((Number) result.get("userId")).longValue();
        }, (email, otp) -> {
            var api = new LiveApiClient();
            if (otp == null) {
                api.post("/api/auth/reset-password/send-otp", Map.of("email", email));
            } else {
                api.post("/api/auth/reset-password", Map.of("email", email, "otp", otp));
            }
        });
        login.setVisible(true);
    }

    private static void logout(MainFrame frame, LiveApiClient api) {
        frame.setLogoutPending(true);
        CompletableFuture.runAsync(() -> {
            try {
                api.logout();
            } catch (Exception error) {
                throw new CompletionException(error);
            }
        }).whenComplete((ignored, error) -> SwingUtilities.invokeLater(() -> {
            frame.dispose();
            showLogin();
            if (error != null) {
                showError(null, "Đã đăng xuất trên máy này, nhưng server chưa xác nhận hủy phiên.", error);
            }
        }));
    }

    private static void changePassword(MainFrame frame, LiveApiClient api,
                                       com.javachat.shared.dto.AuthDtos.ChangePasswordRequest request) {
        CompletableFuture.runAsync(() -> {
            try {
                api.changePassword(request.currentPassword(), request.newPassword());
            } catch (Exception error) {
                throw new CompletionException(error);
            }
        }).whenComplete((ignored, error) -> SwingUtilities.invokeLater(() -> {
            if (!frame.isDisplayable()) return;
            if (error != null) {
                Throwable cause = error;
                while (cause.getCause() != null) cause = cause.getCause();
                frame.setPasswordChangeFailed(cause.getMessage());
                return;
            }
            frame.setPasswordChangeSucceeded();
            frame.dispose();
            showLogin();
            EChatDialog.message(null, "E-Chat",
                    "Đã đổi mật khẩu. Vui lòng đăng nhập lại bằng mật khẩu mới.",
                    EChatDialog.Kind.INFO);
        }));
    }

    private static void loadLive(MainFrame frame, LiveApiClient api) {
        try {
            CompletableFuture.supplyAsync(() -> {
                try {
                    return MockChatStore.fromSnapshot(api.snapshot());
                } catch (Exception error) {
                    throw new RuntimeException(error);
                }
            }).whenComplete((store, error) -> SwingUtilities.invokeLater(() -> {
                if (!frame.isDisplayable()) return;
                if (error != null) showError(frame, "Không tải được dữ liệu từ server. "
                        + "Hãy chạy ServerApp và kiểm tra schema Supabase.", error);
                else bind(frame, store, api);
            }));
        } catch (Exception error) {
            showError(frame, "Cấu hình API không hợp lệ.", error);
        }
    }

    private static void configureDeviceTrust(MainFrame frame, LiveApiClient api) {
        frame.setForgetDeviceListener(api.isTrusted() ? () -> {
            try {
                api.forgetDevice();
                frame.setForgetDeviceListener(null);
                EChatDialog.message(frame, "Chat nhóm",
                        "Từ lần đăng nhập sau, bạn cần nhập PIN khi mở chat nhóm.", EChatDialog.Kind.INFO);
            } catch (java.io.IOException error) {
                showError(frame, "Chưa tắt được tính năng tự mở chat nhóm.", error);
            }
        } : null);
    }

    private static void bind(MainFrame frame, MockChatStore initial, LiveApiClient api) {
        AtomicReference<MockChatStore> current = new AtomicReference<>(initial);
        Set<Long> loadingHistory = new HashSet<>();
        Set<Long> failedHistory = new HashSet<>();
        var groupRequestIds = new java.util.concurrent.ConcurrentHashMap<
                com.javachat.shared.dto.GroupDtos.GroupCreateRequest, java.util.UUID>();
        if (api != null) configureDeviceTrust(frame, api);
        if (api != null && !api.isEncryptionUnlocked()) {
            frame.setUnlockGroupsListener(() -> {
                if (!api.isEncryptionUnlocked()) GroupPinDialog.show(frame, api);
                if (!api.isEncryptionUnlocked()) return;
                configureDeviceTrust(frame, api);
                CompletableFuture.runAsync(() -> syncLiveSnapshot(frame, api, current))
                        .whenComplete((ignored, error) -> SwingUtilities.invokeLater(() -> {
                            if (!frame.isDisplayable()) return;
                            if (error == null) frame.setUnlockGroupsListener(null);
                            else showError(frame, "Chưa tải được nhóm. Hãy bấm mở khóa để thử lại.", error);
                        }));
            });
        }
        frame.setCurrentUserId(initial.currentUserId());
        frame.bindGlobalSearch(initial, api == null ? null : api::messageHistory);
        frame.setNicknameListener(request -> runRemote(frame, api, current, () -> {
            api.post("/api/groups/nickname", Map.of("conversationId", request.conversationId(),
                    "userId", request.userId(), "nickname", request.nickname()));
            return null;
        }));
        Consumer<User> openDirectChat = user -> {
            if (api == null) {
                var conversation = current.get().openDirect(user.id());
                refresh(frame, current.get());
                frame.openConversation(conversation);
            } else {
                frame.showOpeningConversation(user);
                CompletableFuture.supplyAsync(() -> {
                    try {
                        var result = api.post("/api/conversations/direct", Map.of("userId", user.id()));
                        return ((Number) result.get("id")).longValue();
                    } catch (Exception error) {
                        throw new CompletionException(error);
                    }
                }).whenComplete((conversationId, error) -> SwingUtilities.invokeLater(() -> {
                    if (!frame.isDisplayable()) return;
                    if (error != null) {
                        frame.showChats();
                        showError(frame, "Không mở được hội thoại.", error);
                        return;
                    }
                    var conversation = current.get().rememberDirect(conversationId, user.id());
                    refresh(frame, current.get());
                    frame.openConversation(conversation);
                    CompletableFuture.runAsync(() -> syncLiveSnapshot(frame, api, current))
                            .exceptionally(failure -> {
                                System.err.println("Conversation resync failed: " + failure.getMessage());
                                return null;
                            });
                }));
            }
        };
        frame.setOpenFriendConversationListener(openDirectChat);
        frame.setRemoveFriendListener(friend -> {
            if (api == null) {
                current.get().removeFriend(friend.id());
                refresh(frame, current.get());
            } else runRemote(frame, api, current, () -> {
                api.post("/api/friends/remove", Map.of("userId", friend.id()));
                return null;
            });
        });
        Consumer<User> blockAction = user -> {
            if (api == null) {
                current.get().blockUser(user.id());
                refresh(frame, current.get());
            } else runRemote(frame, api, current, () -> {
                api.post("/api/friends/block", Map.of("userId", user.id()));
                return null;
            });
        };
        frame.setBlockFriendListener(blockAction);
        frame.setPeopleBlockUserListener(blockAction);
        frame.setUnblockUserListener(user -> {
            if (api == null) {
                current.get().unblockUser(user.id());
                refresh(frame, current.get());
            } else runRemote(frame, api, current, () -> {
                api.post("/api/friends/unblock", Map.of("userId", user.id()));
                return null;
            });
        });
        if (api != null) frame.setPeopleSearchListener(query -> {
            CompletableFuture.supplyAsync(() -> {
                try {
                    return MockChatStore.fromSnapshot(api.snapshot());
                } catch (java.io.IOException error) {
                    throw new CompletionException(error);
                }
            }).whenComplete((store, error) -> SwingUtilities.invokeLater(() -> {
                if (!frame.isDisplayable()) return;
                if (error != null) showError(frame, "Không tải được kết quả tìm người.", error);
                else {
                    frame.setPeople(store.people());
                    frame.setFriendIds(store.friendIds());
                    frame.setPendingFriendIds(store.pendingFriendIds());
                    frame.setIncomingFriendIds(store.friendList().incomingRequests().stream()
                            .map(request -> request.requesterId()).collect(java.util.stream.Collectors.toSet()));
                    frame.setGroupCandidates(store.people());
                }
            }));
        });
        frame.setPeopleChatListener(openDirectChat);
        frame.setReportSpamListener((messageId, details) -> {
            if (api == null) {
                current.get().reportSpam(messageId, details);
                EChatDialog.message(frame, "E-Chat", "Đã ghi nhận báo cáo trong demo.",
                        EChatDialog.Kind.INFO);
                return;
            }
            CompletableFuture.runAsync(() -> {
                try {
                    api.post("/api/reports/spam", Map.of("messageId", messageId, "details", details));
                } catch (java.io.IOException error) {
                    throw new CompletionException(error);
                }
            }).whenComplete((ignored, error) -> SwingUtilities.invokeLater(() -> {
                if (!frame.isDisplayable()) return;
                if (error != null) showError(frame, "Không gửi được báo cáo spam.", error);
                else EChatDialog.message(frame, "E-Chat", "Đã gửi báo cáo spam.",
                        EChatDialog.Kind.INFO);
            }));
        });
        frame.setOpenConversationListener(item -> {
            long conversationId = item.conversation().id();
            frame.setHistoryLoadState(conversationId, current.get().hasOlderHistory(conversationId),
                    loadingHistory.contains(conversationId), failedHistory.contains(conversationId));
            frame.setMessages(conversationId, current.get().messages(conversationId));
            frame.setConversationMembers(conversationId, current.get().conversationMembers(conversationId));
            frame.setConversationBlocked(conversationId, current.get().isBlockedDirect(conversationId) || current.get().isArchivedGroup(conversationId));
            if (api != null && !current.get().isBlockedDirect(conversationId)
                    && !current.get().isArchivedGroup(conversationId))
                frame.offerUnreadSummary(item, current.get(), api::messageHistory, api::aiChat);
            markReadIfVisible(frame, api, current);
        });
        frame.setLoadOlderMessagesListener(conversationId -> {
            if (!current.get().hasOlderHistory(conversationId)
                    || !loadingHistory.add(conversationId)) return;
            failedHistory.remove(conversationId);
            Long beforeId = current.get().oldestMessageId(conversationId);
            frame.setHistoryLoadState(conversationId, true, true, false);
            CompletableFuture.supplyAsync(() -> {
                try {
                    return api.messageHistory(conversationId, beforeId, 30);
                } catch (java.io.IOException error) {
                    throw new CompletionException(error);
                }
            }).whenComplete((page, error) -> SwingUtilities.invokeLater(() -> {
                loadingHistory.remove(conversationId);
                if (!frame.isDisplayable()) return;
                if (error != null) {
                    failedHistory.add(conversationId);
                    frame.setHistoryLoadState(conversationId, true, false, true);
                    if (frame.isSearchingMessages(conversationId))
                        frame.setMessageSearchState(conversationId, false, true);
                    return;
                }
                current.get().addHistoryPage(conversationId, page.messages(), page.hasMore());
                frame.setHistoryPage(conversationId, current.get().messages(conversationId),
                        current.get().hasOlderHistory(conversationId));
                if (frame.isSearchingMessages(conversationId))
                    loadSearchHistory(frame, api, current, loadingHistory, conversationId);
            }));
        });
        frame.setMessageSearchListener((conversationId, query) -> {
            if (query.isBlank()) {
                frame.setMessageSearchState(conversationId, false, false);
            } else {
                loadSearchHistory(frame, api, current, loadingHistory, conversationId);
            }
        });

        frame.setRespondFriendRequestListener(request -> {
            boolean accept = request.decision() == FriendRequestDecision.ACCEPT;
            if (api == null) {
                current.get().respondToFriendRequest(request.friendshipId(), accept);
                refresh(frame, current.get());
            } else runRemote(frame, api, current, () -> {
                api.post("/api/friend-requests/respond", Map.of(
                        "friendshipId", request.friendshipId(), "accept", accept));
                return null;
            }, success -> {
                if (!success) frame.setFriendRequestResponseError(request.friendshipId());
            });
        });
        frame.setRefreshFriendRequestsListener(() -> {
            if (api == null) {
                refresh(frame, current.get());
            } else CompletableFuture.runAsync(() -> syncLiveSnapshot(frame, api, current))
                    .exceptionally(error -> {
                        SwingUtilities.invokeLater(() -> {
                            if (frame.isDisplayable()) showError(frame,
                                    "Không tải được danh sách yêu cầu kết bạn.", error);
                        });
                        return null;
                    });
        });
        frame.setAddFriendListener(request -> {
            if (api == null) {
                current.get().sendFriendRequest(request.addresseeId());
                refresh(frame, current.get());
            } else runRemote(frame, api, current, () -> {
                MockChatStore latest = MockChatStore.fromSnapshot(api.snapshot());
                if (latest.strangers().stream().noneMatch(user -> user.id() == request.addresseeId()))
                    return null;
                api.post("/api/friend-requests", Map.of("addresseeId", request.addresseeId()));
                return null;
            });
        });
        frame.setClearHistoryListener(conversationId ->
                runRemote(frame, api, current, () -> {
                    api.post("/api/conversations/clear-history", Map.of("conversationId", conversationId));
                    return null;
                }, success -> { }, () -> {
                    frame.setMessages(conversationId, current.get().messages(conversationId));
                    frame.setHistoryLoadState(conversationId,
                            current.get().hasOlderHistory(conversationId), false, false);
                }));
        frame.setHideMessagesListener((conversationId, ids) ->
                runRemote(frame, api, current, () -> {
                    api.post("/api/messages/hide", Map.of("conversationId", conversationId, "messageIds", ids));
                    return null;
                }, success -> { }, () -> refreshLiveMessages(frame, current.get())));
        frame.setRecallMessagesListener((conversationId, ids) ->
                runRemote(frame, api, current, () -> {
                    api.post("/api/messages/recall", Map.of("conversationId", conversationId, "messageIds", ids));
                    return null;
                }, success -> { }, () -> {
                    current.get().recallMessagesLocal(ids);
                    refreshLiveMessages(frame, current.get());
                }));
        frame.setSendMessageListener(request -> {
            if (current.get().isArchivedGroup(request.conversationId())) {
                JOptionPane.showMessageDialog(frame, "Bạn chỉ có thể đọc lịch sử của nhóm đã rời.");
                return;
            }
            sendMessageRemote(frame, api, current, request);
        });
        frame.setCreateGroupListener(request -> {
            frame.setGroupCreatePending(request.name());
            var requestId = groupRequestIds.computeIfAbsent(request, ignored -> java.util.UUID.randomUUID());
            runRemote(frame, api, current, () -> {
                var result = api.post("/api/groups", Map.of(
                        "name", request.name(), "description", request.description(),
                        "memberIds", request.initialMemberIds(), "clientRequestId", requestId.toString(),
                        "rotation", api.prepareInitialRotation(request.initialMemberIds())));
                return ((Number) result.get("id")).longValue();
            }, success -> {
                frame.setGroupCreatePending(null);
                if (success) groupRequestIds.remove(request, requestId);
            });
        });
        frame.setUpdateGroupListener(request -> {
            runRemote(frame, api, current, () -> {
                if (request.avatarUrl() != null) {
                    api.post("/api/groups/avatar", Map.of("conversationId", request.conversationId(),
                            "avatarUrl", request.avatarUrl()));
                } else {
                    api.post("/api/groups/update", Map.of(
                            "conversationId", request.conversationId(), "name", request.name()));
                }
                return null;
            });
        });
        frame.setRemoveGroupMemberListener(request -> {
            runRemote(frame, api, current, () -> {
                var body = new LinkedHashMap<String, Object>();
                body.put("conversationId", request.conversationId());
                body.put("userId", request.userId());
                if (request.userId() == current.get().currentUserId()) {
                    body.put("silent", request.silent());
                } else {
                    body.put("rotation", api.prepareRotation(request.conversationId(), null, request.userId()));
                }
                api.post("/api/groups/remove-member", body);
                return null;
            });
        });
        frame.setAddGroupMemberListener(request -> {
            runRemote(frame, api, current, () -> {
                api.post("/api/groups/add-member", Map.of(
                        "conversationId", request.conversationId(), "userId", request.userId(),
                        "rotation", api.prepareRotation(request.conversationId(), request.userId(), null)));
                return null;
            });
        });
        frame.setMemberRoleListener(request -> {
            runRemote(frame, api, current, () -> {
                api.post("/api/groups/role", Map.of(
                        "conversationId", request.conversationId(), "userId", request.userId(),
                        "role", request.role().name()));
                return null;
            });
        });
        frame.setProfileUpdateListener(request -> {
            CompletableFuture.runAsync(() -> {
                    try {
                        Map<String, Object> body = new LinkedHashMap<>();
                        body.put("displayName", request.displayName());
                        body.put("avatarUrl", request.avatarUrl());
                        body.put("address", request.address());
                        body.put("dateOfBirth", request.dateOfBirth() == null ? null : request.dateOfBirth().toString());
                        body.put("gender", request.gender() == null ? null : request.gender().name());
                        api.post("/api/profile/update", body);
                    } catch (java.io.IOException error) {
                        throw new CompletionException(error);
                    }
                }).whenComplete((ignored, error) -> SwingUtilities.invokeLater(() -> {
                    if (!frame.isDisplayable()) return;
                    if (error != null) {
                        frame.setProfileUpdateFailed("Chưa thể lưu hồ sơ. Vui lòng thử lại.");
                        return;
                    }
                    frame.setProfileUpdateSucceeded(current.get().updateProfile(request));
                    refresh(frame, current.get());
                }));
        });
        frame.setAiSuggestionListener(request -> CompletableFuture.supplyAsync(() -> {
            try {
                return api.aiChat(request);
            } catch (java.io.IOException error) {
                throw new CompletionException(error);
            }
        }).whenComplete((result, error) -> SwingUtilities.invokeLater(() -> {
            if (!frame.isDisplayable()) return;
            if (error == null) {
                frame.setAiSuggestionResult(request.conversationId(), result);
            } else {
                Throwable cause = error.getCause();
                String message = cause instanceof LiveApiClient.ApiException apiError
                        ? apiError.getMessage() : "Không thể kết nối dịch vụ AI. Hãy thử lại.";
                frame.setAiSuggestionError(request.conversationId(), message);
            }
        })));
            frame.setNetworkStatus("Đang kết nối realtime…", false);
            SocketApiClient events = api.openSocket(event -> {
                if (event.type() == MessageType.USER_PRESENCE_CHANGED_EVENT) {
                    PresenceChangedEvent update = ProtocolJson.payload(event.payload(), PresenceChangedEvent.class);
                    SwingUtilities.invokeLater(() -> {
                        if (frame.isDisplayable()) frame.applyPresence(update);
                    });
                } else if (event.type() == MessageType.MESSAGE_CREATED_EVENT) {
                    if (event.payload().isJsonObject() && event.payload().getAsJsonObject().has("groupKeyVersion")
                            && !event.payload().getAsJsonObject().get("groupKeyVersion").isJsonNull()) {
                        if (api.isEncryptionUnlocked())
                            CompletableFuture.runAsync(() -> syncLiveSnapshot(frame, api, current));
                        return;
                    }
                    ChatMessage message = ProtocolJson.payload(event.payload(), ChatMessage.class);
                    SwingUtilities.invokeLater(() -> {
                        if (!frame.isDisplayable()) return;
                        if (current.get().recordLiveMessage(message)) {
                            refreshLiveMessages(frame, current.get());
                            if (frame.activeConversationId() == message.conversationId()
                                    && message.senderId() != null
                                    && message.senderId() != current.get().currentUserId())
                                markReadIfVisible(frame, api, current);
                        } else {
                            CompletableFuture.runAsync(() -> syncLiveSnapshot(frame, api, current))
                                    .exceptionally(error -> {
                                        System.err.println("Message resync failed: " + error.getMessage());
                                        return null;
                                    });
                        }
                    });
                } else if (event.type() == MessageType.MESSAGE_DELETED_EVENT) {
                    MessageRecallEvent recalled = ProtocolJson.payload(event.payload(), MessageRecallEvent.class);
                    SwingUtilities.invokeLater(() -> {
                        if (!frame.isDisplayable()) return;
                        current.get().recallMessagesLocal(recalled.messageIds());
                        refreshLiveMessages(frame, current.get());
                    });
                } else if (event.type() == MessageType.MESSAGE_READ_EVENT) {
                    ConversationReadEvent read = ProtocolJson.payload(event.payload(), ConversationReadEvent.class);
                    SwingUtilities.invokeLater(() -> {
                        if (frame.isDisplayable() && current.get().applyConversationRead(read))
                            refreshLiveMessages(frame, current.get());
                    });
                } else if (event.type() == MessageType.FRIEND_REQUEST_RECEIVED_EVENT
                        || event.type() == MessageType.FRIEND_REQUEST_UPDATED_EVENT
                        || event.type() == MessageType.GROUP_UPDATED_EVENT
                        || event.type() == MessageType.GROUP_CREATED_EVENT
                        || event.type() == MessageType.GROUP_MEMBER_ADDED_EVENT
                        || event.type() == MessageType.GROUP_MEMBER_REMOVED_EVENT) {
                    if (!api.isEncryptionUnlocked() && event.type() != MessageType.FRIEND_REQUEST_RECEIVED_EVENT
                            && event.type() != MessageType.FRIEND_REQUEST_UPDATED_EVENT) return;
                    CompletableFuture.runAsync(() -> syncLiveSnapshot(frame, api, current));
                    var payload = event.payload();
                    if (payload != null && payload.isJsonObject()) {
                        var groupEvent = payload.getAsJsonObject();
                        if (groupEvent.has("groupName") && groupEvent.has("userId")
                                && groupEvent.get("userId").getAsLong() == initial.currentUserId()) {
                            boolean added = event.type() == MessageType.GROUP_MEMBER_ADDED_EVENT;
                            boolean voluntary = groupEvent.has("voluntary") && groupEvent.get("voluntary").getAsBoolean();
                            String message = (added ? "Bạn đã được thêm vào nhóm " :
                                    "Bạn đã bị xóa khỏi nhóm ") + groupEvent.get("groupName").getAsString() + ".";
                            if (!voluntary) SwingUtilities.invokeLater(() -> {
                                if (frame.isDisplayable()) JOptionPane.showMessageDialog(frame, message,
                                        "Thông báo nhóm", JOptionPane.INFORMATION_MESSAGE);
                            });
                        }
                    }
                }
            }, connection -> {
                SwingUtilities.invokeLater(() -> {
                    if (frame.isDisplayable()) frame.setNetworkStatus(null, false);
                });
                CompletableFuture.runAsync(() -> syncLiveSnapshot(frame, api, current));
                connection.request(MessageType.FRIEND_LIST_REQUEST, Map.of(),
                        MessageType.FRIEND_LIST_RESPONSE, FriendListResponse.class)
                        .whenComplete((friends, error) -> SwingUtilities.invokeLater(() -> {
                            if (frame.isDisplayable() && error == null) frame.setFriendList(friends);
                        }));
            }, () -> SwingUtilities.invokeLater(() -> {
                if (frame.isDisplayable()) frame.setNetworkStatus(
                        "Mất kết nối realtime. Ứng dụng sẽ tự thử lại.", true);
            }), () -> SwingUtilities.invokeLater(() -> {
                if (!frame.isDisplayable()) return;
                frame.dispose();
                showLogin();
                EChatDialog.message(null, "E-Chat", "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
                        EChatDialog.Kind.WARNING);
            }));
            frame.setReconnectListener(() -> {
                frame.setNetworkStatus("Đang kết nối lại…", false);
                events.reconnect();
            });
            Timer presenceTimer = new Timer(15_000, event -> CompletableFuture.supplyAsync(() -> {
                try {
                    return api.onlineFriendIds();
                } catch (Exception error) {
                    return null;
                }
            }).thenAccept(ids -> SwingUtilities.invokeLater(() -> {
                if (frame.isDisplayable() && ids != null) frame.setOnlineUserIds(ids);
            })));
            presenceTimer.start();
            frame.addWindowListener(new WindowAdapter() {
                @Override public void windowClosed(WindowEvent event) {
                    presenceTimer.stop();
                    events.close();
                }
            });
        refreshSnapshot(frame, initial);
    }

    /** Keep loading older pages while a text search is open; matching runs on decrypted client messages. */
    private static void loadSearchHistory(MainFrame frame, LiveApiClient api,
                                          AtomicReference<MockChatStore> current,
                                          Set<Long> loadingHistory, long conversationId) {
        if (!frame.isSearchingMessages(conversationId)) return;
        if (api == null || !current.get().hasOlderHistory(conversationId)) {
            frame.setMessageSearchState(conversationId, false, false);
            return;
        }
        frame.setMessageSearchState(conversationId, true, false);
        if (!loadingHistory.add(conversationId)) return;
        Long beforeId = current.get().oldestMessageId(conversationId);
        CompletableFuture.supplyAsync(() -> {
            try {
                return api.messageHistory(conversationId, beforeId, 100);
            } catch (java.io.IOException error) {
                throw new CompletionException(error);
            }
        }).whenComplete((page, error) -> SwingUtilities.invokeLater(() -> {
            loadingHistory.remove(conversationId);
            if (!frame.isDisplayable()) return;
            if (error != null) {
                frame.setMessageSearchState(conversationId, false, true);
                return;
            }
            current.get().addHistoryPage(conversationId, page.messages(), page.hasMore());
            frame.setHistoryPage(conversationId, current.get().messages(conversationId),
                    current.get().hasOlderHistory(conversationId));
            if (frame.isSearchingMessages(conversationId))
                loadSearchHistory(frame, api, current, loadingHistory, conversationId);
        }));
    }

    private static void refreshSnapshot(MainFrame frame, MockChatStore store) {
        frame.setOnlineUserIds(store.friendList().onlineFriendIds());
        refresh(frame, store);
    }

    private static void refresh(MainFrame frame, MockChatStore store) {
        frame.setCurrentUser(store.currentUser());
        frame.setPeople(store.people());
        frame.setFriendIds(store.friendIds());
        frame.setPendingFriendIds(store.pendingFriendIds());
        frame.setIncomingFriendIds(store.friendList().incomingRequests().stream()
                .map(request -> request.requesterId()).collect(java.util.stream.Collectors.toSet()));
        frame.updateFriendLists(store.friendList());
        frame.setFriendRequestUsers(store.requestUsers());
        frame.setGroupCandidates(store.friendList().friends());
        frame.setGroupUsers(store.allUsers());
        frame.setChatUsers(store.allUsers());
        frame.setGroups(store.myGroups());
        frame.setConversationMembers(frame.activeConversationId(), store.conversationMembers(frame.activeConversationId()));
        frame.setConversations(store.conversationSummaries());
        long activeConversationId = frame.activeConversationId();
        frame.setConversationBlocked(activeConversationId, store.isBlockedDirect(activeConversationId) || store.isArchivedGroup(activeConversationId));
    }

    private static void runRemote(MainFrame frame, LiveApiClient api,
                                  AtomicReference<MockChatStore> current, RemoteAction action) {
        runRemote(frame, api, current, action, success -> { });
    }

    private static void runRemote(MainFrame frame, LiveApiClient api,
                                  AtomicReference<MockChatStore> current, RemoteAction action,
                                  java.util.function.Consumer<Boolean> finished) {
        runRemote(frame, api, current, action, finished, () -> { });
    }

    private static void runRemote(MainFrame frame, LiveApiClient api,
                                  AtomicReference<MockChatStore> current, RemoteAction action,
                                  java.util.function.Consumer<Boolean> finished, Runnable afterRefresh) {
        CompletableFuture.supplyAsync(() -> {
            Long conversationId;
            try {
                conversationId = action.run();
            } catch (Exception error) {
                throw new CompletionException(error);
            }
            try {
                return new RemoteResult(conversationId, MockChatStore.fromSnapshot(api.snapshot()), null);
            } catch (Exception error) {
                return new RemoteResult(conversationId, null, error);
            }
        }).whenComplete((result, error) -> SwingUtilities.invokeLater(() -> {
            if (!frame.isDisplayable()) return;
            finished.accept(error == null && result.refreshError() == null);
            if (error != null) {
                if (error.getCause() instanceof java.net.http.HttpTimeoutException) {
                    showError(frame, "Server chưa xác nhận kết quả. Hãy kiểm tra dữ liệu trước khi thử lại.", error);
                } else {
                    showError(frame, "Không lưu được thay đổi lên Supabase.", error);
                }
                return;
            }
            if (result.refreshError() != null) {
                showError(frame, "Đã lưu thay đổi nhưng chưa tải lại được giao diện. Đừng thực hiện lại thao tác này.",
                        result.refreshError());
                return;
            }
            current.get().mergeLiveSnapshot(result.store());
            refreshSnapshot(frame, current.get());
            afterRefresh.run();
            if (result.conversationId() != null) {
                var conversation = current.get().conversationSummaries().stream()
                        .filter(item -> item.conversation().id() == result.conversationId())
                        .findFirst();
                if (conversation.isPresent()) frame.openConversation(conversation.get());
                else {
                    frame.showChats();
                    showError(frame, "Đã lưu hội thoại nhưng chưa tải được vào màn hình chat.",
                            new IllegalStateException("Conversation " + result.conversationId()
                                    + " is missing from the refreshed snapshot"));
                }
            }
        }));
    }

    private static void sendMessageRemote(MainFrame frame, LiveApiClient api,
                                          AtomicReference<MockChatStore> current, MessageSendRequest request) {
        frame.updatePendingMessage(request, false, false);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("conversationId", request.conversationId());
        body.put("replyToId", request.replyToId());
        body.put("content", request.content());
        body.put("clientRequestId", request.clientMessageId().toString());
        boolean group = current.get().conversationSummaries().stream().anyMatch(summary ->
                summary.conversation().id() == request.conversationId()
                        && summary.conversation().type() == com.javachat.shared.model.ConversationType.GROUP);
        CompletableFuture.supplyAsync(() -> {
            try {
                if (group) api.encryptGroupMessage(request.conversationId(), body);
                var payload = api.post("/api/messages", body);
                if (!group) return payload;
                return Map.of("id", payload.get("id"), "message",
                        api.decodeMessage(com.javachat.shared.json.Json.object(payload.get("message"))));
            } catch (java.io.IOException error) {
                throw new CompletionException(error);
            }
        }).whenComplete((payload, error) -> SwingUtilities.invokeLater(() -> {
            if (!frame.isDisplayable()) return;
            frame.updatePendingMessage(request, error != null, error == null);
            if (error != null) {
                if (group) showError(frame, "Không gửi được tin nhắn nhóm.", error);
                return;
            }
            if (payload.get("message") instanceof Map<?, ?>) {
                current.get().receiveMessage(com.javachat.shared.json.Json.object(payload.get("message")));
                refreshLiveMessages(frame, current.get());
            }
            CompletableFuture.runAsync(() -> syncLiveSnapshot(frame, api, current))
                    .exceptionally(failure -> {
                        System.err.println("Sent message resync failed: " + failure.getMessage());
                        return null;
                    });
        }));
    }

    private static void syncLiveSnapshot(MainFrame frame, LiveApiClient api,
                                         AtomicReference<MockChatStore> current) {
        try {
            boolean locked = !api.isEncryptionUnlocked();
            MockChatStore latest = MockChatStore.fromSnapshot(api.snapshot());
            SwingUtilities.invokeLater(() -> {
                if (!frame.isDisplayable() || (locked && api.isEncryptionUnlocked())) return;
                current.get().mergeLiveSnapshot(latest);
                refreshSnapshot(frame, current.get());
                refreshLiveMessages(frame, current.get());
                markReadIfVisible(frame, api, current);
            });
        } catch (java.io.IOException error) {
            throw new CompletionException(error);
        }
    }

    private static void refreshLiveMessages(MainFrame frame, MockChatStore store) {
        frame.setConversations(store.conversationSummaries());
        long conversationId = frame.activeConversationId();
        if (conversationId > 0) {
            frame.setMessages(conversationId, store.messages(conversationId));
            frame.setConversationMembers(conversationId, store.conversationMembers(conversationId));
            frame.setConversationBlocked(conversationId, store.isBlockedDirect(conversationId) || store.isArchivedGroup(conversationId));
        }
    }

    private static void markReadIfVisible(MainFrame frame, LiveApiClient api,
                                          AtomicReference<MockChatStore> current) {
        long conversationId = frame.activeConversationId();
        if (api == null || conversationId <= 0 || current.get().isArchivedGroup(conversationId)) return;
        Long messageId = current.get().latestVisibleMessageId(conversationId);
        if (messageId == null) return;
        CompletableFuture.supplyAsync(() -> {
            try {
                return api.post("/api/conversations/read", Map.of(
                        "conversationId", conversationId, "messageId", messageId));
            } catch (java.io.IOException error) {
                throw new CompletionException(error);
            }
        }).whenComplete((payload, error) -> SwingUtilities.invokeLater(() -> {
            if (!frame.isDisplayable()) return;
            if (error != null) {
                System.err.println("Read receipt failed: " + error.getMessage());
                return;
            }
            ConversationReadEvent read = new ConversationReadEvent(conversationId,
                    current.get().currentUserId(), messageId,
                    Instant.parse(String.valueOf(payload.get("lastReadAt"))),
                    ((Number) payload.get("unreadCount")).intValue());
            if (current.get().applyConversationRead(read)) refreshLiveMessages(frame, current.get());
        }));
    }

    private static void showError(MainFrame frame, String message, Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        EChatDialog.message(frame, "E-Chat", message + "\n" + cause.getMessage(),
                EChatDialog.Kind.ERROR);
    }

    @FunctionalInterface
    private interface RemoteAction {
        Long run() throws Exception;
    }

    private record RemoteResult(Long conversationId, MockChatStore store, Exception refreshError) { }
    private record MessageRecallEvent(long conversationId, List<Long> messageIds) { }
}
