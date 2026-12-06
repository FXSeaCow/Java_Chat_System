package com.javachat.user.ui.chat;

import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.ChatMessageStatus;
import com.javachat.shared.model.ChatMessageType;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

public final class HistorySearchPanelSmokeTest {
    private HistorySearchPanelSmokeTest() { }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            HistorySearchPanel panel = new HistorySearchPanel();
            AtomicLong selected = new AtomicLong(-1);
            panel.setSelectMessageListener(selected::set);
            panel.setMessages(List.of(new ChatMessage(42L, 1L, 2L, null,
                    "Tìm đúng tin này", ChatMessageType.TEXT, ChatMessageStatus.SENT,
                    Instant.now(), null, List.of())));
            find(panel, JTextField.class).setText("đúng tin");
            JScrollPane scroll = find(panel, JScrollPane.class);
            JButton result = find(scroll.getViewport().getView(), JButton.class);
            JLabel text = find(result, JLabel.class);
            text.dispatchEvent(new MouseEvent(text, MouseEvent.MOUSE_CLICKED,
                    System.currentTimeMillis(), 0, 4, 4, 1, false, MouseEvent.BUTTON1));
            if (selected.get() != 42L) throw new AssertionError("clicking result text selects the message");
        });
        System.out.println("HistorySearchPanelSmokeTest passed");
    }

    private static <T extends Component> T find(Component root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof Container container)
            for (Component child : container.getComponents()) {
                try { return find(child, type); }
                catch (IllegalStateException ignored) { }
            }
        throw new IllegalStateException("Component not found: " + type.getSimpleName());
    }
}
