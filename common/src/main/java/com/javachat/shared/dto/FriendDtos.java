package com.javachat.shared.dto;

import com.javachat.shared.model.Friendship;
import com.javachat.shared.model.User;

import java.util.List;

public final class FriendDtos {
    private FriendDtos() {
    }

    public enum FriendRequestDecision {
        ACCEPT,
        REJECT
    }

    public record FriendListResponse(
            List<User> friends,
            List<Friendship> incomingRequests,
            List<Friendship> outgoingRequests,
            List<Long> onlineFriendIds,
            List<User> blockedUsers) {
        public FriendListResponse {
            friends = friends == null ? List.of() : List.copyOf(friends);
            incomingRequests = incomingRequests == null ? List.of() : List.copyOf(incomingRequests);
            outgoingRequests = outgoingRequests == null ? List.of() : List.copyOf(outgoingRequests);
            onlineFriendIds = onlineFriendIds == null ? List.of() : List.copyOf(onlineFriendIds);
            blockedUsers = blockedUsers == null ? List.of() : List.copyOf(blockedUsers);
        }

        public FriendListResponse(List<User> friends, List<Friendship> incomingRequests,
                                  List<Friendship> outgoingRequests, List<Long> onlineFriendIds) {
            this(friends, incomingRequests, outgoingRequests, onlineFriendIds, List.of());
        }

        public FriendListResponse(List<User> friends, List<Friendship> incomingRequests,
                                  List<Friendship> outgoingRequests) {
            this(friends, incomingRequests, outgoingRequests, List.of(), List.of());
        }
    }

    public record SendRequest(long addresseeId) {
    }

    public record RespondRequest(long friendshipId, FriendRequestDecision decision) {
    }

    public record FriendshipResponse(Friendship friendship) {
    }

    public record FriendshipEvent(Friendship friendship, User actor) {
    }

    public record UserRelationRequest(long userId) {
    }
}
