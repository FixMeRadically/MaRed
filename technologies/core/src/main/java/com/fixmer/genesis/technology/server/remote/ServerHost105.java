package com.fixmer.genesis.technology.server.remote;

import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/** Standalone window over the same owner controls as the in-game server page. */
public final class ServerHost105 {
    @FunctionalInterface public interface Installer { Path deploy(Path server) throws Exception; }
    private ServerHost105() {}

    public static void show(Path initial, Path java, Installer installer) {
        new Window(initial, new ServerControl.Options(java, null, (server, action) -> installer.deploy(server))).show();
    }

    private static final class Window {
        private final JFrame frame = new JFrame("Genesis · Сервер");
        private final JTextField folder;
        private final JButton browse = new JButton("Выбрать…");
        private final JButton primary = new JButton("Запустить");
        private final JButton more = new JButton("Ещё");
        private final JTextArea status = new JTextArea(3, 40);
        private final ServerControl control = new ServerControl(false);
        private final ServerControl.Options options;
        private final Timer timer = new Timer(500, event -> refresh());
        private String localError = "";

        Window(Path initial, ServerControl.Options options) {
            folder = new JTextField(initial.toString());
            this.options = options;
        }

        void show() {
            frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
            var body = new JPanel(new BorderLayout(10, 16));
            body.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
            var location = new JPanel(new BorderLayout(8, 6));
            location.add(new JLabel("Папка сервера"), BorderLayout.NORTH);
            location.add(folder, BorderLayout.CENTER);
            location.add(browse, BorderLayout.EAST);
            body.add(location, BorderLayout.NORTH);
            status.setLineWrap(true);
            status.setWrapStyleWord(true);
            status.setEditable(false);
            status.setOpaque(false);
            body.add(status, BorderLayout.CENTER);
            var actions = new JPanel(new BorderLayout(8, 0));
            actions.add(primary, BorderLayout.WEST);
            actions.add(more, BorderLayout.EAST);
            body.add(actions, BorderLayout.SOUTH);
            browse.addActionListener(event -> choose());
            primary.addActionListener(event -> {
                control.poll(folder.getText());
                var view = control.snapshot().view();
                if (view.needsReview()) recover();
                else if (view.canStart()) action(ServerControl.Action.parse(view.operation()));
            });
            more.addActionListener(event -> menu());
            frame.setContentPane(body);
            frame.setSize(570, 230);
            frame.setMinimumSize(new Dimension(420, 230));
            frame.setLocationRelativeTo(null);
            frame.addWindowListener(new WindowAdapter() {
                @Override public void windowClosing(WindowEvent event) {
                    if (control.snapshot().working()) return;
                    timer.stop();
                    control.close();
                    frame.dispose();
                }
            });
            frame.setVisible(true);
            refresh();
            timer.start();
        }

        private void choose() {
            var chooser = new JFileChooser(folder.getText().trim());
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
                folder.setText(chooser.getSelectedFile().toString());
                localError = "";
                refresh();
            }
        }

        private void refresh() {
            control.poll(folder.getText());
            var state = control.snapshot();
            var view = state.view();
            primary.setText(view.needsReview() ? "Восстановление" :
                    view.operation().equals("restart") ? "Перезапустить" : "Запустить");
            primary.setEnabled(view.canStart() || view.needsReview() && !state.busy());
            folder.setEditable(!state.working());
            browse.setEnabled(!state.working());
            more.setEnabled(!state.busy() && !state.folder().isBlank());
            String message = state.working() ? "Выполняется…" : state.waiting()
                    ? "Команда отправлена. Сервер выполняет её…" : phase(view.phase());
            String result = state.result();
            String detail = switch (result) {
                case "", "DONE", "QUEUED", "REPORT_SAVED" -> view.error();
                default -> result;
            };
            if (!localError.isEmpty()) message += "\n" + localError;
            else if (!detail.isEmpty()) message += "\n" + hint(detail);
            else if (result.equals("REPORT_SAVED")) message += "\nОтчёт сохранён: " + state.report().getFileName();
            status.setText(message);
        }

        private void action(ServerControl.Action action) {
            localError = "";
            control.submit(folder.getText(), action, options, result ->
                    SwingUtilities.invokeLater(() -> { if (frame.isDisplayable()) refresh(); }));
            refresh();
        }

        private void recover() {
            if ("true".equals(control.snapshot().state().get("repairPending"))) {
                action(ServerControl.Action.REPAIR);
            } else if (JOptionPane.showConfirmDialog(frame,
                    "Подтвердите, что проверили журнал и совместимость мира с восстановленными модами.",
                    "Проверка восстановления", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                action(ServerControl.Action.ACKNOWLEDGE);
            }
        }

        private void menu() {
            control.poll(folder.getText());
            var state = control.snapshot();
            if (state.busy() || state.folder().isBlank() || state.view().phase().equals("READING")) return;
            var menu = new JPopupMenu();
            if (state.view().canStop()) {
                menu.add("Сохранить мир и остановить").addActionListener(event -> action(ServerControl.Action.STOP));
            }
            menu.add("Сохранить отчёт ZIP").addActionListener(event -> action(ServerControl.Action.REPORT));
            if (state.report() != null) {
                menu.add("Открыть папку отчёта").addActionListener(event -> {
                    try {
                        Desktop.getDesktop().open(state.report().getParent().toFile());
                    } catch (Exception unavailable) {
                        localError = "Не удалось открыть папку отчёта.";
                        refresh();
                    }
                });
            }
            menu.show(more, 0, more.getHeight());
        }

        String phase(String p){return switch(p){case "UNSELECTED"->"Выбери папку сервера.";case "READING"->"Проверяем состояние…";case "RUNNING"->"Сервер работает.";case "CHECKING"->"Проверяем настройки перед перезапуском…";case "STARTING","RESTARTING"->"Сервер запускается…";case "STOPPING"->"Сохраняем мир и останавливаем сервер…";case "RECOVERY_REQUIRED"->"Нужна проверка восстановления. Открой продвинутые настройки.";case "WAITING_FOR_STOP"->"Ожидаем завершения сервера. Он остаётся под управлением.";case "FAILED","BOOTSTRAP_FAILED_RESTORED"->"Не удалось запустить сервер. Сохрани отчёт в продвинутых настройках.";case "OWNER_UNAVAILABLE"->"Контроллер не отвечает. Сохрани отчёт.";case "INVALID_FOLDER"->"Папка не найдена. Проверь выбранный путь.";default->"Готов к запуску.";};}
        String hint(String code) {
            return switch (ServerView105.hint(code)) {
                case "eula" -> "Прими EULA в eula.txt, если согласен с её условиями.";
                case "port" -> "Порт занят. Останови ранее запущенный сервер.";
                case "runtime" -> "Проверь, что выбрана папка установленного NeoForge 1.21.1 сервера.";
                case "java" -> "Нужен JDK 21.";
                case "python" -> "Установи Python 3.11 или новее на хосте.";
                case "ack" -> "Сервер не подтвердил команду. Проверь его состояние и журнал.";
                case "pending" -> "Восстановление файлов ещё не завершено.";
                case "folder" -> "Выбери существующую папку сервера.";
                case "host_platform" -> "Управляемый запуск поддерживает Windows и Linux.";
                case "linux_scope_unconfirmed" -> "Журнал не подтверждает выход всех процессов сервера Linux. Проверь состояние хоста и отчёт.";
                case "linux_start" -> "Не удалось запустить игровой процесс Linux. Проверь аргументы NeoForge и журналы.";
                default -> "Причина записана в логах. Сохрани отчёт ZIP.";
            };
        }
    }
}
