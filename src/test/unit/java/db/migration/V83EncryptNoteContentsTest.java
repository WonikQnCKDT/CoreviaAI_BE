package db.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Base64;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.note.crypto.NoteContentCipher;

class V83EncryptNoteContentsTest {

	private static final String KEY = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
	private final NoteContentCipher cipher = new NoteContentCipher(KEY);

	private Connection connection;

	@BeforeEach
	void setUp() throws SQLException {
		connection = DriverManager.getConnection("jdbc:h2:mem:v82;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
		try (Statement st = connection.createStatement()) {
			st.execute("create table notes (id bigint primary key, content clob)");
			st.execute("create table note_versions (id bigint primary key, content clob)");
			st.execute("insert into notes values (1, '개인 노트 평문 MARKER'), (2, null), (3, '')");
			st.execute("insert into note_versions values (10, '발행본 평문 MARKER')");
		}
	}

	@AfterEach
	void tearDown() throws SQLException {
		try (Statement st = connection.createStatement()) {
			st.execute("drop all objects");
		}
		connection.close();
	}

	@Test
	void 기존_평문_노트와_발행본을_암호문으로_바꾸고_원문은_복호화로_그대로_나온다() throws SQLException {
		V83__encrypt_note_contents.encryptColumn(connection, cipher, "notes");
		V83__encrypt_note_contents.encryptColumn(connection, cipher, "note_versions");

		final String stored = read("select content from notes where id = 1");
		assertThat(stored).doesNotContain("MARKER");
		assertThat(cipher.decrypt(stored)).isEqualTo("개인 노트 평문 MARKER");
		assertThat(cipher.decrypt(read("select content from notes where id = 3"))).isEmpty();
		assertThat(cipher.decrypt(read("select content from note_versions where id = 10")))
			.isEqualTo("발행본 평문 MARKER");
	}

	@Test
	void 내용이_null인_행은_null로_남는다() throws SQLException {
		V83__encrypt_note_contents.encryptColumn(connection, cipher, "notes");

		assertThat(read("select content from notes where id = 2")).isNull();
	}

	private String read(final String sql) throws SQLException {
		try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery(sql)) {
			rs.next();
			return rs.getString(1);
		}
	}
}
