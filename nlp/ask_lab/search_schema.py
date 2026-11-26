"""Optional edition guard without requiring an unmerged backend migration.

The current team dev schema is V1--V5. Edition tables may exist in a separately
integrated deployment; only then add its current-edition constraint. A partial
edition schema is an error, not a reason to widen search scope.
"""


def edition_clause(connection):
    members, families = connection.execute(
        "SELECT to_regclass('document_family_members'), to_regclass('document_families')"
    ).fetchone()
    if members is None and families is None:
        return ""
    if members is None or families is None:
        raise RuntimeError("Incomplete document edition schema")
    return """ AND NOT EXISTS(
        SELECT 1 FROM document_family_members own WHERE own.document_id=d.id
        AND d.id IS DISTINCT FROM (
            SELECT newer.id FROM document_family_members m
            JOIN documents newer ON newer.id=m.document_id
            JOIN document_families f ON f.id=m.family_id
            WHERE m.family_id=own.family_id AND f.business_id=d.business_id
              AND newer.effective_date<=(now() AT TIME ZONE 'Asia/Seoul')::date
            ORDER BY newer.effective_date DESC,newer.id DESC LIMIT 1))"""
