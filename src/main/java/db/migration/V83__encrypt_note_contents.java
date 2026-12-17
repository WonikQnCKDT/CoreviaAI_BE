package db.migration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.wonik.coreviaai_be.domain.feature.note.crypto.NoteContentCipher;

/**
 * 기존 노트 본문 암호화 전환. notes.content와 note_versions.content의 평문을 AES-GCM 암호문으로 바꾼다.
 * Flyway가 한 번만 실행하고 PostgreSQL에서는 한 트랜잭션으로 묶인다. 이 시점의 값은 전부 평문이므로 조건 없이 모두 암호화한다.
 * 키는 spring.flyway.placeholders.note-encryption-key(NOTE_ENCRYPTION_KEY)로 받는다.
 */
public class V83__encrypt_note_contents extends BaseJavaMigration {

	static final String KEY_PLACEHOLDER = "note-encryption-key";

	@Override
	public void migrate(final Context context) throws Exception {
		final NoteContentCipher cipher = new NoteContentCipher(
			context.getConfiguration().getPlaceholders().get(KEY_PLACEHOLDER));
		encryptColumn(context.getConnection(), cipher, "notes");
		encryptColumn(context.getConnection(), cipher, "note_versions");
	}

	static void encryptColumn(final Connection connection, final NoteContentCipher cipher, final String table)
		throws SQLException {
		final List<Long> ids = new ArrayList<>();
		final List<String> plains = new ArrayList<>();
		try (Statement select = connection.createStatement();
			ResultSet rows = select.executeQuery("select id, content from " + table + " where content is not null")) {
			while (rows.next()) {
				ids.add(rows.getLong(1));
				plains.add(rows.getString(2));
			}
		}
		try (PreparedStatement update = connection.prepareStatement(
			"update " + table + " set content = ? where id = ?")) {
			for (int i = 0; i < ids.size(); i++) {
				update.setString(1, cipher.encrypt(plains.get(i)));
				update.setLong(2, ids.get(i));
				update.addBatch();
			}
			update.executeBatch();
		}
	}
}
