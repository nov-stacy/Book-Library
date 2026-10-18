package ru.homebooks.desktop;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class DesktopLibraryApp {
    private static final Color PAPER = new Color(0xFFFDF9);
    private static final Color PANEL = Color.WHITE;
    private static final Color RAIL = new Color(0xF2EDF1);
    private static final Color INK = new Color(0x302836);
    private static final Color MUTED = new Color(0x796F7B);
    private static final Color LINE = new Color(0xE4DDE3);
    private static final Color PLUM = new Color(0x65466E);
    private static final Color SOFT = new Color(0xEEE7F0);
    private static final Color GREEN = new Color(0x39705C);

    private final LibraryRepository repository = new LibraryRepository();
    private final JFrame frame = new JFrame("Моя библиотека — клиент для ноутбука");
    private final CardLayout pages = new CardLayout();
    private final JPanel pageHost = new JPanel(pages);
    private final JLabel status = new JLabel();
    private final JLabel connection = new JLabel("●  Проверяем подключение телефона…");
    private final JButton pendingChanges = secondaryButton("Нет изменений");
    private final JButton undo = secondaryButton("Отменить");
    private final JButton saveToPhone = primaryButton("Сохранить на телефон");
    private final JButton distributeNavigation = navigationButton("Распределить");
    private final JButton auditNavigation = navigationButton("Проверить данные");
    private final DistributionPanel distributionPanel = new DistributionPanel();
    private final AuditPanel auditPanel = new AuditPanel();
    private AndroidDeviceBridge.Device connectedDevice;

    public static void main(String[] args) {
        if (args.length == 1 && "--self-test".equals(args[0])) {
            selfTest();
            return;
        }
        if (args.length == 1 && "--device-check".equals(args[0])) {
            AndroidDeviceBridge.Device device = AndroidDeviceBridge.detect();
            if (device == null) throw new IllegalStateException("Android device was not detected");
            System.out.println("Android device detected: " + device.name() + " (" + device.serial() + ")");
            return;
        }
        if (args.length == 1 && "--library-check".equals(args[0])) {
            AndroidDeviceBridge.Device device = AndroidDeviceBridge.detect();
            if (device == null) throw new IllegalStateException("Android device was not detected");
            try {
                AndroidDeviceBridge.LibrarySnapshot snapshot = AndroidDeviceBridge.loadLibrary(device);
                System.out.println("Library loaded read-only: " + snapshot.books().size()
                    + " books, " + snapshot.collections().size() + " collections");
            } catch (Exception failure) {
                throw new IllegalStateException("Library could not be loaded", failure);
            }
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // The default Swing theme is a safe fallback.
            }
            new DesktopLibraryApp().show();
        });
    }

    private DesktopLibraryApp() {
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(980, 680));
        frame.setSize(1180, 780);
        frame.setLocationByPlatform(true);
        frame.setContentPane(buildWindow());
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                closeWindow();
            }
        });
        installShortcuts();
        refreshNavigation();
    }

    private void show() {
        frame.setVisible(true);
        refreshPhoneConnection();
    }

    private JComponent buildWindow() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(PAPER);
        root.add(buildSidebar(), BorderLayout.WEST);
        pageHost.setBackground(PAPER);
        pageHost.add(distributionPanel, "distribute");
        pageHost.add(auditPanel, "audit");
        root.add(pageHost, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(14, 0));
        footer.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, LINE),
            new EmptyBorder(10, 14, 10, 14)
        ));
        footer.setBackground(PANEL);
        connection.setForeground(MUTED);
        connection.setFont(connection.getFont().deriveFont(12f));
        footer.add(connection, BorderLayout.WEST);
        status.setForeground(MUTED);
        status.setFont(status.getFont().deriveFont(12f));
        footer.add(status, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        undo.addActionListener(event -> undoLastChange());
        pendingChanges.addActionListener(event -> showPendingChanges());
        saveToPhone.addActionListener(event -> saveChangesToPhone());
        actions.add(undo);
        actions.add(pendingChanges);
        actions.add(saveToPhone);
        footer.add(actions, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);
        return root;
    }

    private JComponent buildSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBackground(RAIL);
        sidebar.setBorder(new EmptyBorder(24, 12, 16, 12));
        sidebar.setPreferredSize(new Dimension(190, 0));

        JLabel brand = new JLabel("<html><span style='font-size:20px'>Моя библиотека</span><br><span style='font-size:11px'>настольный редактор</span></html>");
        brand.setForeground(PLUM);
        brand.setBorder(new EmptyBorder(0, 8, 26, 8));
        sidebar.add(brand);
        sidebar.add(distributeNavigation);
        sidebar.add(Box.createVerticalStrut(5));
        sidebar.add(auditNavigation);
        sidebar.add(Box.createVerticalStrut(5));
        JButton connect = navigationButton("Проверить телефон");
        connect.addActionListener(event -> refreshPhoneConnection());
        sidebar.add(connect);
        sidebar.add(Box.createVerticalGlue());
        JLabel note = new JLabel("<html>Изменения пока<br>хранятся только<br>на компьютере</html>");
        note.setForeground(MUTED);
        note.setFont(note.getFont().deriveFont(11f));
        note.setBorder(new EmptyBorder(10, 8, 4, 8));
        sidebar.add(note);

        distributeNavigation.addActionListener(event -> showPage("distribute"));
        auditNavigation.addActionListener(event -> showPage("audit"));
        return sidebar;
    }

    private void refreshPhoneConnection() {
        connection.setText("●  Проверяем подключение телефона…");
        connection.setForeground(MUTED);
        new SwingWorker<AndroidDeviceBridge.Device, Void>() {
            @Override protected AndroidDeviceBridge.Device doInBackground() {
                return AndroidDeviceBridge.detect();
            }

            @Override protected void done() {
                try {
                    AndroidDeviceBridge.Device device = get();
                    if (device == null) {
                        connectedDevice = null;
                        connection.setText("●  Телефон не найден");
                        connection.setForeground(MUTED);
                    } else {
                        connectedDevice = device;
                        connection.setText("●  Подключён: " + device.name());
                        connection.setForeground(GREEN);
                        if (repository.pendingCount() == 0) {
                            loadPhoneLibrary(device);
                        } else {
                            status.setText("Телефон найден · черновик не перезагружен");
                        }
                    }
                    refreshNavigation();
                } catch (Exception failure) {
                    connectedDevice = null;
                    connection.setText("●  ADB недоступен");
                    connection.setForeground(MUTED);
                    refreshNavigation();
                }
            }
        }.execute();
    }

    private void loadPhoneLibrary(AndroidDeviceBridge.Device device) {
        connection.setText("●  Загружаем библиотеку с " + device.name() + "…");
        connection.setForeground(MUTED);
        status.setText("Создаём локальную копию базы только для чтения…");
        distributeNavigation.setEnabled(false);
        auditNavigation.setEnabled(false);
        new SwingWorker<AndroidDeviceBridge.LibrarySnapshot, Void>() {
            @Override protected AndroidDeviceBridge.LibrarySnapshot doInBackground() throws Exception {
                return AndroidDeviceBridge.loadLibrary(device);
            }

            @Override protected void done() {
                distributeNavigation.setEnabled(true);
                auditNavigation.setEnabled(true);
                try {
                    AndroidDeviceBridge.LibrarySnapshot snapshot = get();
                    if (connectedDevice == null || !connectedDevice.serial().equals(device.serial())) return;
                    repository.replaceFromPhone(snapshot.books(), snapshot.collections());
                    distributionPanel.refresh();
                    auditPanel.refresh();
                    refreshNavigation();
                    connection.setText("●  Загружено с " + device.name() + ": " + snapshot.books().size() + " книг");
                    connection.setForeground(GREEN);
                    status.setText("Коллекций: " + snapshot.collections().size() + " · база открыта только для чтения");
                } catch (Exception failure) {
                    Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                    connection.setText("●  Телефон подключён · библиотека не загружена");
                    connection.setForeground(MUTED);
                    status.setText(cause.getMessage() == null ? "Не удалось прочитать библиотеку" : cause.getMessage());
                }
            }
        }.execute();
    }

    private void showPage(String page) {
        pages.show(pageHost, page);
        if ("audit".equals(page)) auditPanel.refresh();
        distributeNavigation.setBackground("distribute".equals(page) ? SOFT : RAIL);
        auditNavigation.setBackground("audit".equals(page) ? SOFT : RAIL);
        refreshNavigation();
    }

    private void refreshNavigation() {
        distributeNavigation.setText("Распределить   " + repository.unassignedCount());
        auditNavigation.setText("Проверить данные   " + repository.incompleteCount());
        int changed = repository.pendingCount();
        pendingChanges.setText(changed == 0 ? "Нет изменений" : "Изменено книг: " + changed);
        pendingChanges.setEnabled(changed > 0);
        undo.setEnabled(repository.canUndo());
        saveToPhone.setEnabled(changed > 0);
        status.setText("Без коллекции: " + repository.unassignedCount() + "   ·   Неполных карточек: " + repository.incompleteCount());
    }

    private static JButton navigationButton(String text) {
        JButton button = new JButton(text);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        button.setPreferredSize(new Dimension(165, 42));
        button.setBorder(new EmptyBorder(9, 11, 9, 11));
        button.setBackground(RAIL);
        button.setForeground(INK);
        button.setFocusPainted(false);
        button.setOpaque(true);
        return button;
    }

    private static JPanel header(String title, String subtitle) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(PAPER);
        panel.setBorder(new EmptyBorder(22, 24, 18, 24));
        JLabel heading = new JLabel("<html><span style='font-size:24px'>" + title + "</span><br><span style='font-size:11px;color:#796f7b'>" + subtitle + "</span></html>");
        heading.setForeground(INK);
        panel.add(heading, BorderLayout.WEST);
        return panel;
    }

    private static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(PLUM);
        button.setForeground(Color.WHITE);
        button.setBorder(new EmptyBorder(9, 14, 9, 14));
        button.setFocusPainted(false);
        button.setOpaque(true);
        return button;
    }

    private static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(PANEL);
        button.setForeground(INK);
        button.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(LINE),
            new EmptyBorder(8, 12, 8, 12)
        ));
        button.setFocusPainted(false);
        button.setOpaque(true);
        return button;
    }

    private void installShortcuts() {
        JRootPane root = frame.getRootPane();
        int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke('Z', shortcut), "undo-change");
        root.getActionMap().put("undo-change", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { undoLastChange(); }
        });
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke('S', shortcut), "save-phone");
        root.getActionMap().put("save-phone", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { saveChangesToPhone(); }
        });
    }

    private void undoLastChange() {
        if (!repository.canUndo()) return;
        repository.undo();
        distributionPanel.refresh();
        auditPanel.refresh();
        refreshNavigation();
        status.setText("Последнее изменение отменено");
    }

    private void showPendingChanges() {
        List<BookRecord> changed = repository.changedBooks();
        if (changed.isEmpty()) return;
        StringBuilder message = new StringBuilder("Изменённые карточки:\n\n");
        int limit = Math.min(changed.size(), 12);
        for (int index = 0; index < limit; index++) {
            BookRecord book = changed.get(index);
            message.append("• ").append(book.title).append(" — ")
                .append(book.collection.isBlank() ? "без коллекции" : book.collection).append('\n');
        }
        if (changed.size() > limit) message.append("\nИ ещё: ").append(changed.size() - limit);
        Object[] options = {"Продолжить редактирование", "Отменить все изменения"};
        int result = JOptionPane.showOptionDialog(frame, message.toString(), "Черновик изменений",
            JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
        if (result == 1) {
            int confirmation = JOptionPane.showConfirmDialog(frame,
                "Вернуть все карточки к состоянию последней синхронизации?",
                "Отменить все изменения", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (confirmation == JOptionPane.OK_OPTION) {
                repository.discardChanges();
                distributionPanel.refresh();
                auditPanel.refresh();
                refreshNavigation();
                status.setText("Черновик очищен");
            }
        }
    }

    private void saveChangesToPhone() {
        if (repository.pendingCount() == 0) return;
        if (connectedDevice == null) {
            JOptionPane.showMessageDialog(frame,
                "Подключите разблокированный Android-телефон по USB и разрешите отладку.",
                "Телефон не подключён", JOptionPane.WARNING_MESSAGE);
            refreshPhoneConnection();
            return;
        }
        String message = "Готово к отправке: " + repository.pendingCount() + " книг.\n\n"
            + "Редактор и проверка изменений уже работают. Для фактической записи нужен "
            + "протокол импорта со стороны приложения на телефоне; без него клиент не будет "
            + "небезопасно изменять внутреннюю базу напрямую.";
        JOptionPane.showMessageDialog(frame, message, "Сохранение подготовлено", JOptionPane.INFORMATION_MESSAGE);
    }

    private void closeWindow() {
        if (repository.pendingCount() > 0) {
            int result = JOptionPane.showConfirmDialog(frame,
                "Есть несохранённые изменения в " + repository.pendingCount() + " карточках. Закрыть приложение?",
                "Несохранённый черновик", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (result != JOptionPane.YES_OPTION) return;
        }
        frame.dispose();
    }

    private final class DistributionPanel extends JPanel {
        private final BookTableModel tableModel = new BookTableModel();
        private final JTable table = new JTable(tableModel);
        private final JTextField bookSearch = new JTextField();
        private final JComboBox<String> bookFilter = new JComboBox<>(new String[]{"Без коллекции", "С пропусками", "Все книги"});
        private final DefaultListModel<String> collectionModel = new DefaultListModel<>();
        private final JList<String> collectionList = new JList<>(collectionModel);
        private final JTextField collectionSearch = new JTextField();
        private final JLabel selectedLabel = new JLabel("Выберите книги в таблице");

        DistributionPanel() {
            super(new BorderLayout());
            setBackground(PAPER);
            add(header("Разложить по коллекциям", "Выберите несколько книг и назначьте коллекцию одним действием"), BorderLayout.NORTH);

            JPanel body = new JPanel(new BorderLayout(12, 0));
            body.setBackground(PAPER);
            body.setBorder(new EmptyBorder(0, 22, 18, 22));
            body.add(buildBooks(), BorderLayout.CENTER);
            body.add(buildCollections(), BorderLayout.EAST);
            add(body, BorderLayout.CENTER);
            refreshCollections();
            refreshBooks();
        }

        private JComponent buildBooks() {
            JPanel panel = new JPanel(new BorderLayout(0, 10));
            panel.setBackground(PANEL);
            panel.setBorder(BorderFactory.createLineBorder(LINE));
            JPanel tools = new JPanel(new BorderLayout(8, 0));
            tools.setBackground(PANEL);
            tools.setBorder(new EmptyBorder(10, 10, 0, 10));
            bookSearch.putClientProperty("JTextField.placeholderText", "Название, автор или ISBN");
            tools.add(bookSearch, BorderLayout.CENTER);
            tools.add(bookFilter, BorderLayout.EAST);
            panel.add(tools, BorderLayout.NORTH);

            table.setRowHeight(42);
            table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            table.setShowGrid(false);
            table.setIntercellSpacing(new Dimension(0, 0));
            table.setSelectionBackground(SOFT);
            table.setSelectionForeground(INK);
            table.getTableHeader().setReorderingAllowed(false);
            table.getColumnModel().getColumn(0).setPreferredWidth(260);
            table.getColumnModel().getColumn(1).setPreferredWidth(150);
            table.getColumnModel().getColumn(2).setPreferredWidth(210);
            table.getColumnModel().getColumn(3).setPreferredWidth(75);
            table.getColumnModel().getColumn(3).setCellRenderer(new CompletenessRenderer());
            table.getSelectionModel().addListSelectionListener(event -> updateSelectionLabel());
            table.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent event) {
                    if (event.getClickCount() == 2 && table.getSelectedRow() >= 0) editBook(tableModel.bookAt(table.convertRowIndexToModel(table.getSelectedRow())));
                }
            });
            panel.add(new JScrollPane(table), BorderLayout.CENTER);

            JPanel bottom = new JPanel(new BorderLayout());
            bottom.setBackground(PANEL);
            bottom.setBorder(new EmptyBorder(0, 10, 10, 10));
            selectedLabel.setForeground(MUTED);
            bottom.add(selectedLabel, BorderLayout.WEST);
            JButton selectAll = new JButton("Выбрать все показанные");
            selectAll.addActionListener(event -> table.selectAll());
            bottom.add(selectAll, BorderLayout.EAST);
            panel.add(bottom, BorderLayout.SOUTH);

            listen(bookSearch, this::refreshBooks);
            bookFilter.addActionListener(event -> refreshBooks());
            return panel;
        }

        private JComponent buildCollections() {
            JPanel panel = new JPanel(new BorderLayout(0, 9));
            panel.setPreferredSize(new Dimension(290, 0));
            panel.setBackground(PANEL);
            panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE), new EmptyBorder(10, 10, 10, 10)));
            JLabel title = new JLabel("Куда переместить");
            title.setForeground(INK);
            title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
            panel.add(title, BorderLayout.NORTH);

            JPanel center = new JPanel(new BorderLayout(0, 8));
            center.setBackground(PANEL);
            collectionSearch.putClientProperty("JTextField.placeholderText", "Найти среди " + repository.collections().size() + " коллекций");
            center.add(collectionSearch, BorderLayout.NORTH);
            collectionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            collectionList.setFixedCellHeight(36);
            collectionList.setSelectionBackground(SOFT);
            collectionList.setSelectionForeground(PLUM);
            collectionList.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent event) {
                    if (event.getClickCount() == 2) assignSelected();
                }
            });
            center.add(new JScrollPane(collectionList), BorderLayout.CENTER);
            panel.add(center, BorderLayout.CENTER);

            JButton assign = primaryButton("Назначить выбранным");
            assign.addActionListener(event -> assignSelected());
            panel.add(assign, BorderLayout.SOUTH);
            listen(collectionSearch, this::refreshCollections);
            return panel;
        }

        private void refreshBooks() {
            String mode = (String) bookFilter.getSelectedItem();
            String query = bookSearch.getText();
            List<BookRecord> visible = repository.books().stream()
                .filter(book -> book.matches(query))
                .filter(book -> "Все книги".equals(mode)
                    || "Без коллекции".equals(mode) && (book.collection == null || book.collection.isBlank())
                    || "С пропусками".equals(mode) && !book.missingFields().isEmpty())
                .collect(Collectors.toList());
            tableModel.setBooks(visible);
            updateSelectionLabel();
        }

        private void refreshCollections() {
            String query = collectionSearch.getText().trim().toLowerCase(Locale.ROOT);
            String selected = collectionList.getSelectedValue();
            collectionModel.clear();
            repository.collections().stream()
                .filter(value -> value.toLowerCase(Locale.ROOT).contains(query))
                .forEach(collectionModel::addElement);
            if (selected != null) collectionList.setSelectedValue(selected, true);
        }

        private void assignSelected() {
            List<BookRecord> selected = selectedBooks();
            String collection = collectionList.getSelectedValue();
            if (selected.isEmpty()) {
                JOptionPane.showMessageDialog(frame, "Выберите одну или несколько книг.", "Нет выбранных книг", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (collection == null) {
                JOptionPane.showMessageDialog(frame, "Найдите и выберите коллекцию справа.", "Коллекция не выбрана", JOptionPane.WARNING_MESSAGE);
                return;
            }
            repository.assignCollection(selected, collection);
            refreshBooks();
            auditPanel.refresh();
            refreshNavigation();
            status.setText("Перемещено книг: " + selected.size() + " · «" + collection + "»");
        }

        private List<BookRecord> selectedBooks() {
            List<BookRecord> selected = new ArrayList<>();
            for (int row : table.getSelectedRows()) selected.add(tableModel.bookAt(table.convertRowIndexToModel(row)));
            return selected;
        }

        private void updateSelectionLabel() {
            int selected = table.getSelectedRowCount();
            selectedLabel.setText(selected == 0 ? "Выберите книги в таблице" : "Выбрано книг: " + selected);
        }

        void refresh() {
            refreshBooks();
            refreshCollections();
        }
    }

    private final class AuditPanel extends JPanel {
        private final AuditTableModel tableModel = new AuditTableModel();
        private final JTable table = new JTable(tableModel);
        private final JTextField search = new JTextField();
        private final JComboBox<String> missingField = new JComboBox<>(new String[]{"Все проблемы", "Автор", "Коллекция", "Статус", "Тип", "Местонахождение", "Обложка"});

        AuditPanel() {
            super(new BorderLayout());
            setBackground(PAPER);
            JPanel top = header("Проверка данных", "Фильтруйте карточки по отсутствующему полю и исправляйте их по очереди");
            JButton edit = primaryButton("Исправить выбранную карточку");
            edit.addActionListener(event -> editSelected());
            top.add(edit, BorderLayout.EAST);
            add(top, BorderLayout.NORTH);

            JPanel body = new JPanel(new BorderLayout(0, 10));
            body.setBackground(PAPER);
            body.setBorder(new EmptyBorder(0, 22, 18, 22));
            JPanel tools = new JPanel(new BorderLayout(9, 0));
            tools.setBackground(PAPER);
            search.putClientProperty("JTextField.placeholderText", "Найти книгу");
            tools.add(search, BorderLayout.CENTER);
            tools.add(missingField, BorderLayout.EAST);
            body.add(tools, BorderLayout.NORTH);

            table.setRowHeight(44);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.setShowGrid(false);
            table.setIntercellSpacing(new Dimension(0, 0));
            table.setSelectionBackground(SOFT);
            table.setSelectionForeground(INK);
            table.getTableHeader().setReorderingAllowed(false);
            table.getColumnModel().getColumn(0).setPreferredWidth(270);
            table.getColumnModel().getColumn(1).setPreferredWidth(180);
            table.getColumnModel().getColumn(2).setPreferredWidth(330);
            table.getColumnModel().getColumn(3).setPreferredWidth(80);
            table.getColumnModel().getColumn(3).setCellRenderer(new CompletenessRenderer());
            table.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent event) {
                    if (event.getClickCount() == 2) editSelected();
                }
            });
            body.add(new JScrollPane(table), BorderLayout.CENTER);
            add(body, BorderLayout.CENTER);
            listen(search, this::refresh);
            missingField.addActionListener(event -> refresh());
            refresh();
        }

        void refresh() {
            String query = search.getText();
            String field = (String) missingField.getSelectedItem();
            List<BookRecord> visible = repository.books().stream()
                .filter(book -> book.matches(query))
                .filter(book -> "Все проблемы".equals(field) ? !book.missingFields().isEmpty() : book.missingFields().contains(field))
                .sorted((left, right) -> Integer.compare(left.completeness(), right.completeness()))
                .collect(Collectors.toList());
            tableModel.setBooks(visible);
        }

        private void editSelected() {
            int row = table.getSelectedRow();
            if (row < 0) {
                JOptionPane.showMessageDialog(frame, "Выберите карточку в таблице.", "Карточка не выбрана", JOptionPane.WARNING_MESSAGE);
                return;
            }
            editBook(tableModel.bookAt(table.convertRowIndexToModel(row)));
        }
    }

    private void editBook(BookRecord book) {
        JTextField title = new JTextField(book.title);
        JTextField author = new JTextField(book.author);
        JTextField isbn = new JTextField(book.isbn);
        JComboBox<String> collection = new JComboBox<>(repository.collections().toArray(String[]::new));
        collection.setEditable(true);
        collection.setSelectedItem(book.collection);
        JComboBox<String> readingStatus = new JComboBox<>(new String[]{"", "Хочу прочитать", "Читаю", "Прочитано"});
        readingStatus.setSelectedItem(book.status);
        JTextField type = new JTextField(book.type);
        JComboBox<String> location = new JComboBox<>(new String[]{"", "У меня", "У родителей"});
        location.setSelectedItem(book.location);
        JCheckBox cover = new JCheckBox("Обложка сохранена", book.hasCover);

        JPanel form = new JPanel(new GridLayout(0, 2, 8, 8));
        form.setBorder(new EmptyBorder(8, 8, 8, 8));
        addField(form, "Название", title);
        addField(form, "Автор", author);
        addField(form, "ISBN", isbn);
        addField(form, "Коллекция", collection);
        addField(form, "Статус", readingStatus);
        addField(form, "Тип", type);
        addField(form, "Местонахождение", location);
        form.add(new JLabel("Обложка"));
        form.add(cover);

        int result = JOptionPane.showConfirmDialog(frame, form, "Карточка книги", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) return;
        if (title.getText().trim().isEmpty()) {
            JOptionPane.showMessageDialog(frame, "Название книги обязательно.", "Карточка не сохранена", JOptionPane.WARNING_MESSAGE);
            return;
        }
        repository.updateBook(
            book,
            title.getText().trim(),
            author.getText().trim(),
            isbn.getText().trim(),
            selectedText(collection),
            selectedText(readingStatus),
            type.getText().trim(),
            selectedText(location),
            cover.isSelected()
        );
        distributionPanel.refresh();
        auditPanel.refresh();
        refreshNavigation();
        status.setText("Карточка добавлена в черновик: " + book.title);
    }

    private static void addField(JPanel form, String label, JComponent input) {
        JLabel name = new JLabel(label);
        name.setForeground(MUTED);
        form.add(name);
        form.add(input);
    }

    private static String selectedText(JComboBox<?> field) {
        Object selected = field.getSelectedItem();
        return selected == null ? "" : selected.toString().trim();
    }

    private static void listen(JTextField field, Runnable changed) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { changed.run(); }
            @Override public void removeUpdate(DocumentEvent event) { changed.run(); }
            @Override public void changedUpdate(DocumentEvent event) { changed.run(); }
        });
    }

    private static final class BookTableModel extends AbstractTableModel {
        private final String[] columns = {"Книга", "Коллекция", "Отсутствующие данные", "Заполнено"};
        private List<BookRecord> books = new ArrayList<>();

        void setBooks(List<BookRecord> books) {
            this.books = new ArrayList<>(books);
            fireTableDataChanged();
        }

        BookRecord bookAt(int row) { return books.get(row); }
        @Override public int getRowCount() { return books.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }
        @Override public Object getValueAt(int row, int column) {
            BookRecord book = books.get(row);
            return switch (column) {
                case 0 -> book.title + "  —  " + (book.author.isBlank() ? "Автор не указан" : book.author);
                case 1 -> book.collection.isBlank() ? "Без коллекции" : book.collection;
                case 2 -> book.missingFields().isEmpty() ? "Все данные есть" : String.join(", ", book.missingFields());
                default -> book.completeness();
            };
        }
    }

    private static final class AuditTableModel extends AbstractTableModel {
        private final String[] columns = {"Книга", "Коллекция", "Отсутствующие данные", "Заполнено"};
        private List<BookRecord> books = new ArrayList<>();

        void setBooks(List<BookRecord> books) {
            this.books = new ArrayList<>(books);
            fireTableDataChanged();
        }

        BookRecord bookAt(int row) { return books.get(row); }
        @Override public int getRowCount() { return books.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }
        @Override public Object getValueAt(int row, int column) {
            BookRecord book = books.get(row);
            return switch (column) {
                case 0 -> book.title + "  —  " + (book.author.isBlank() ? "Автор не указан" : book.author);
                case 1 -> book.collection.isBlank() ? "Без коллекции" : book.collection;
                case 2 -> String.join(", ", book.missingFields());
                default -> book.completeness();
            };
        }
    }

    private static final class CompletenessRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                  boolean focused, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value + "%", selected, focused, row, column);
            label.setHorizontalAlignment(SwingConstants.RIGHT);
            if (!selected) label.setForeground(((Integer) value) == 100 ? GREEN : PLUM);
            return label;
        }
    }

    private static void selfTest() {
        LibraryRepository repository = new LibraryRepository();
        if (repository.books().size() != 12) throw new IllegalStateException("Unexpected sample size");
        long before = repository.unassignedCount();
        BookRecord first = repository.books().get(0);
        if (!first.missingFields().contains("Коллекция")) throw new IllegalStateException("Missing collection was not detected");
        repository.assignCollection(List.of(first), "Рисование");
        if (repository.unassignedCount() != before - 1) throw new IllegalStateException("Collection assignment failed");
        if (first.completeness() != 100) throw new IllegalStateException("Completeness was not recalculated");
        if (repository.pendingCount() != 1) throw new IllegalStateException("Pending change was not tracked");
        if (!repository.canUndo()) throw new IllegalStateException("Undo history was not created");
        repository.undo();
        if (repository.unassignedCount() != before) throw new IllegalStateException("Undo failed");
        if (repository.pendingCount() != 0) throw new IllegalStateException("Undo did not clear pending change");
        System.out.println("Desktop model verification passed");
    }
}
