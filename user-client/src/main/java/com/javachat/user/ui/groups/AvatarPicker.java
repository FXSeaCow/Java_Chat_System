package com.javachat.user.ui.groups;

import com.javachat.user.ui.chat.ChatPanel;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.function.Consumer;

import static com.javachat.user.ui.groups.GroupEditDialog.panel;
import static com.javachat.user.ui.groups.GroupUi.*;

/** Folder browsing and image decoding run off the event dispatch thread. */
final class AvatarPicker extends JPanel {
    private static final FileNameExtensionFilter IMAGES = new FileNameExtensionFilter("JPG, PNG", "jpg", "jpeg", "png");
    private final Field path = new Field("Thư mục hoặc đường dẫn ảnh");
    private final Btn up = new Btn("↑", Kind.SOFT);
    private final JList<File> files = new JList<>();
    private final JPanel portrait = panel(new GridBagLayout());
    private final JLabel status = hint("");
    private final JLabel filename = section("");
    private final JButton save;
    private final String name;
    private final String currentPhoto;
    private File folder = new File(System.getProperty("user.home"));
    private String image;
    private record Directory(File folder, File[] entries, File selected) {}
    private SwingWorker<Directory, Void> listing;
    private SwingWorker<String, Void> loading;

    AvatarPicker(String name, String currentPhoto, JButton save, Consumer<String> submit) {
        super(new BorderLayout(0, 12));
        setOpaque(false);
        this.save = save;
        this.name = name;
        this.currentPhoto = currentPhoto;
        save.setEnabled(false);
        save.addActionListener(e -> {
            if (image != null) submit.accept(image);
        });
        JPanel navigation = panel(new BorderLayout(8, 0));
        up.setToolTipText("Thư mục cha");
        up.setFont(font(Font.BOLD, 18));
        up.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
        up.addActionListener(e -> browse(folder.getParentFile()));
        JPanel location = panel(new BorderLayout(6, 0));
        location.add(up, BorderLayout.WEST);
        Btn drives = new Btn("Ổ đĩa", Kind.SOFT);
        drives.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        drives.addActionListener(e -> {
            JPopupMenu menu = new JPopupMenu();
            for (File root : File.listRoots()) menu.add(root.getPath()).addActionListener(a -> browse(root));
            menu.show(drives, 0, drives.getHeight());
        });
        location.add(drives);
        navigation.add(location, BorderLayout.WEST);
        path.setToolTipText("Dán đường dẫn thư mục hoặc ảnh rồi nhấn Enter");
        path.addActionListener(e -> {
            File file = new File(path.getText().strip().replace("\"", ""));
            browse(file.isAbsolute() ? file : new File(folder, file.getPath()));
        });
        onChange(path, () -> {
            if (image != null || loading != null) reset("Nhấn Enter để mở đường dẫn.");
        });
        navigation.add(path);
        Btn go = new Btn("Mở", Kind.SOFT);
        go.addActionListener(e -> path.postActionEvent());
        navigation.add(go, BorderLayout.EAST);
        JPanel top = panel(new BorderLayout(0, 10));
        top.add(navigation, BorderLayout.NORTH);
        JPanel shortcuts = panel(new GridLayout(1, 4, 8, 0));
        File home = folder;
        shortcut(shortcuts, "Thư mục cá nhân", home);
        shortcut(shortcuts, "Tải xuống", new File(home, "Downloads"));
        shortcut(shortcuts, "Hình ảnh", new File(home, "Pictures"));
        shortcut(shortcuts, "Màn hình nền", new File(home, "Desktop"));
        top.add(shortcuts);
        add(top, BorderLayout.NORTH);

        JPanel main = panel(new BorderLayout(16, 0));
        files.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        files.setFixedCellHeight(36);
        files.setFixedCellWidth(390);
        files.setBackground(CARD);
        files.setSelectionBackground(SOFT_HOVER);
        files.setSelectionForeground(INK);
        files.setForeground(INK);
        files.setFont(font(Font.PLAIN, 14));
        files.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                     boolean selected, boolean focus) {
                File file = (File) value;
                super.getListCellRendererComponent(list, file.getName(), index, selected, false);
                setIcon(UIManager.getIcon(file.isDirectory() ? "FileView.directoryIcon" : "FileView.fileIcon"));
                setIconTextGap(10);
                setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
                return this;
            }
        });
        files.addListSelectionListener(event -> {
            if (event.getValueIsAdjusting()) return;
            File file = files.getSelectedValue();
            if (file == null) return;
            if (file.isDirectory()) reset("Nhấp đúp để mở thư mục.");
            else preview(file);
        });
        files.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) openSelected();
            }
        });
        files.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
        files.getActionMap().put("open", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { openSelected(); }
        });
        JScrollPane scroll = new JScrollPane(files);
        thinScroll(scroll);
        Round listBox = new Round(new BorderLayout(), 16, CARD, BORDER);
        listBox.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        listBox.add(scroll);
        main.add(listBox);
        Round preview = new Round(new BorderLayout(), 16, ROW, BORDER);
        preview.setBorder(BorderFactory.createEmptyBorder(18, 12, 18, 12));
        preview.setPreferredSize(new Dimension(246, 280));
        JLabel title = section("Xem trước");
        title.setHorizontalAlignment(SwingConstants.CENTER);
        preview.add(title, BorderLayout.NORTH);
        preview.add(portrait);
        filename.setHorizontalAlignment(SwingConstants.CENTER);
        preview.add(filename, BorderLayout.SOUTH);
        main.add(preview, BorderLayout.EAST);
        main.setPreferredSize(new Dimension(680, 280));
        add(main);
        status.setFont(font(Font.PLAIN, 13));
        add(status, BorderLayout.SOUTH);
        browse(folder);
    }

    private void shortcut(JPanel bar, String label, File directory) {
        Btn button = new Btn(label, Kind.SOFT);
        button.setBorder(BorderFactory.createEmptyBorder(8, 4, 8, 4));
        button.addActionListener(e -> browse(directory));
        bar.add(button);
    }

    private void openSelected() {
        File file = files.getSelectedValue();
        if (file != null && file.isDirectory()) browse(file);
    }

    private void browse(File target) {
        if (target == null) return;
        if (listing != null) listing.cancel(true);
        reset("Đang mở thư mục…");
        files.setListData(new File[0]);
        listing = new SwingWorker<>() {
            @Override protected Directory doInBackground() throws IOException {
                File selected = target.isFile() && IMAGES.accept(target) ? target : null;
                File directory = selected == null ? target : target.getParentFile();
                File[] entries = directory.listFiles(f -> !f.isHidden() && IMAGES.accept(f));
                if (entries == null) throw new IOException();
                Arrays.sort(entries, Comparator.comparing(File::isDirectory).reversed()
                        .thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER));
                return new Directory(directory, entries, selected);
            }
            @Override protected void done() {
                if (isCancelled()) return;
                try {
                    Directory result = get();
                    folder = result.folder();
                    up.setEnabled(folder.getParentFile() != null);
                    path.setText(folder.getPath());
                    files.setListData(result.entries());
                    status.setText(result.entries().length == 0 ? "Thư mục trống hoặc không có ảnh phù hợp."
                            : "Nhấp đúp để mở thư mục. Chọn một ảnh để xem trước.");
                    if (result.selected() != null) {
                        files.setSelectedValue(result.selected(), true);
                        if (files.getSelectedValue() == null) preview(result.selected());
                    }
                } catch (Exception ex) {
                    error("Không mở được đường dẫn này. Hãy chọn thư mục hoặc ảnh JPG, PNG.");
                }
            }
        };
        listing.execute();
    }

    private void reset(String text) {
        if (loading != null) loading.cancel(true);
        loading = null;
        save.setEnabled(false);
        image = null;
        status.setForeground(MUTED);
        status.setText(text);
        showImage(currentPhoto, "Ảnh hiện tại");
    }

    private void error(String message) {
        reset(message);
        status.setForeground(DANGER);
    }

    private void showImage(String data, String label) {
        portrait.removeAll();
        portrait.add(new ChatPanel.SenderAvatar(name, data, 160));
        portrait.revalidate();
        portrait.repaint();
        filename.setText(label);
        filename.setToolTipText(label);
    }

    private void preview(File file) {
        reset("Đang đọc ảnh…");
        loading = new SwingWorker<>() {
            @Override protected String doInBackground() throws IOException { return AvatarPhoto.encode(file); }
            @Override protected void done() {
                if (isCancelled()) return;
                try {
                    image = get();
                    showImage(image, file.getName());
                    status.setText("Ảnh sẽ được cắt vuông ở giữa và hiển thị trong khung tròn.");
                    save.setEnabled(true);
                } catch (Exception ex) { error("Không đọc được ảnh. Chọn ảnh JPG hoặc PNG tối đa 10 MB."); }
            }
        };
        loading.execute();
    }

    @Override public void removeNotify() {
        if (listing != null) listing.cancel(true);
        if (loading != null) loading.cancel(true);
        super.removeNotify();
    }
}
