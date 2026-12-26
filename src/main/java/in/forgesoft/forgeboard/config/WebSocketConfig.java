package in.forgesoft.forgeboard.config;

import in.forgesoft.forgeboard.domain.AppUser;
import in.forgesoft.forgeboard.domain.Board;
import in.forgesoft.forgeboard.repo.AppUserRepository;
import in.forgesoft.forgeboard.repo.BoardRepository;
import in.forgesoft.forgeboard.repo.WorkspaceMemberRepository;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final AppUserRepository users;
    private final BoardRepository boards;
    private final WorkspaceMemberRepository members;

    public WebSocketConfig(AppUserRepository users, BoardRepository boards, WorkspaceMemberRepository members) {
        this.users = users;
        this.boards = boards;
        this.members = members;
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        config.enableSimpleBroker("/topic");
        config.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").withSockJS();
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null || accessor.getCommand() != StompCommand.SUBSCRIBE) return message;
                String destination = accessor.getDestination();
                if (destination == null || !(destination.matches("/topic/boards/[0-9]+") || destination.matches("/topic/workspaces/[0-9]+"))) {
                    throw new AccessDeniedException("Subscription destination is not allowed.");
                }
                if (accessor.getUser() == null) throw new AccessDeniedException("Sign-in required.");
                AppUser user = users.findByEmailIgnoreCase(accessor.getUser().getName())
                        .filter(AppUser::isEnabled)
                        .orElseThrow(() -> new AccessDeniedException("Account not found."));
                if (destination.startsWith("/topic/boards/")) {
                    Long boardId = Long.valueOf(destination.substring("/topic/boards/".length()));
                    Board board = boards.findById(boardId).orElseThrow(() -> new AccessDeniedException("Board not found."));
                    if (members.findByWorkspaceIdAndUserId(board.getWorkspaceId(), user.getId()).isEmpty()) {
                        throw new AccessDeniedException("You do not belong to this workspace.");
                    }
                } else {
                    Long workspaceId = Long.valueOf(destination.substring("/topic/workspaces/".length()));
                    if (!members.existsByWorkspaceIdAndUserId(workspaceId, user.getId())) {
                        throw new AccessDeniedException("You do not belong to this workspace.");
                    }
                }
                return message;
            }
        });
    }
}
