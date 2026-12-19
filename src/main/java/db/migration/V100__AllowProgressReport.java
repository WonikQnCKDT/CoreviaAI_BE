package db.migration;

import java.sql.*;
import java.util.*;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public class V100__AllowProgressReport extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws SQLException {
        Connection db = context.getConnection();

        for (String table : List.of("note_tags", "note_template_tags")) {
            String sql = """
                SELECT t.constraint_name, c.check_clause
                FROM information_schema.table_constraints t
                JOIN information_schema.check_constraints c
                  ON c.constraint_schema = t.constraint_schema
                 AND c.constraint_name = t.constraint_name
                WHERE t.table_schema = current_schema
                  AND t.constraint_type = 'CHECK'
                  AND lower(t.table_name) = ?
                """;

            List<String> names = new ArrayList<>();

            try (PreparedStatement ps = db.prepareStatement(sql)) {
                ps.setString(1, table);

                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String rule = rs.getString(2)
                            .toUpperCase(Locale.ROOT);

                        if (rule.contains("TAG_CODE")
                            && rule.contains("WORKLOG")
                            && rule.contains("MEETING")
                            && rule.contains("WEEKLY_REPORT")) {
                            names.add(rs.getString(1));
                        }
                    }
                }
            }

            if (names.size() != 1) {
                throw new SQLException(
                    "Check V60 constraints: " + table);
            }

            String quote = db.getMetaData()
                .getIdentifierQuoteString();

            String name = names.get(0)
                .replace(quote, quote + quote);

            try (Statement st = db.createStatement()) {
                st.execute(
                    "ALTER TABLE " + table
                    + " ADD CONSTRAINT ck_" + table
                    + "_tag_v100 CHECK (tag_code IN "
                    + "('WORKLOG','MEETING','WEEKLY_REPORT','PROGRESS_REPORT'))"
                );

                st.execute(
                    "ALTER TABLE " + table
                    + " DROP CONSTRAINT "
                    + quote + name + quote
                );
            }
        }
    }
}
