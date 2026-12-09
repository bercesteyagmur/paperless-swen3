from datetime import datetime

import flet as ft
import httpx

from api import change_document, get_json, search_documents, upload_pdf
from tags import tag_editor


NAV_GREEN = "#123d2e"
PRIMARY_BLUE = "#0d6efd"
PAGE_BACKGROUND = "#f5f7fb"


def uploaded_at(document: dict) -> str:
    value = document.get("uploadedAt")
    if not value:
        return "Unknown"
    try:
        return datetime.fromisoformat(value).strftime("%d.%m.%Y %H:%M")
    except ValueError:
        return value


def document_tags(document: dict) -> ft.Control:
    tags = document.get("tags") or []
    if not tags:
        return ft.Text("No tags", size=12, color=ft.Colors.ON_SURFACE_VARIANT)

    return ft.Row(
        wrap=True,
        spacing=4,
        run_spacing=4,
        controls=[
            ft.Container(
                padding=ft.Padding.symmetric(horizontal=8, vertical=3),
                bgcolor="#e9ecef",
                border_radius=12,
                content=ft.Text(tag["name"], size=12, semantics_label=f"Tag: {tag['name']}"),
            )
            for tag in tags
        ],
    )


async def main(page: ft.Page) -> None:
    page.title = "Paperless"
    page.theme_mode = ft.ThemeMode.LIGHT
    page.theme = ft.Theme(
        scaffold_bgcolor=PAGE_BACKGROUND,
        color_scheme=ft.ColorScheme(primary=PRIMARY_BLUE, error="#dc3545"),
    )
    page.scroll = ft.ScrollMode.AUTO
    body = ft.Container(
        padding=16,
        bgcolor=ft.Colors.WHITE,
        border=ft.Border.all(1, "#dee2e6"),
        border_radius=12,
    )
    page.add(ft.SafeArea(content=ft.Container(padding=16, content=body)))
    list_status = ft.Text(visible=False)
    selected_tag = "all"

    def show_loading(*controls: ft.Control) -> ft.Column:
        screen = ft.Column(
            controls=[*controls, ft.ProgressRing()],
            horizontal_alignment=ft.CrossAxisAlignment.STRETCH,
        )
        body.content = screen
        page.update()
        return screen

    def show_result(screen: ft.Column, *controls: ft.Control) -> None:
        if body.content is screen:
            screen.controls = list(controls)
            page.update()

    async def show_documents(_event=None) -> None:
        nonlocal selected_tag
        heading = ft.Text("Uploaded Files", size=24, weight=ft.FontWeight.BOLD)
        upload_button.visible = True
        list_controls = [heading, list_status]
        screen = show_loading(*list_controls)
        try:
            documents = await get_json("/api/files")
        except (httpx.HTTPError, ValueError):
            show_result(
                screen,
                *list_controls,
                ft.Text("Could not load documents."),
                ft.TextButton("Try again", on_click=show_documents),
            )
            return

        documents_by_id = {document["id"]: document for document in documents}
        matching_ids = None
        search_version = 0
        search_pending = False
        search_status = ft.Text(visible=False)
        tag_filters: list[ft.Chip] = []

        def render_documents() -> None:
            for chip in tag_filters:
                chip.selected = chip.data == selected_tag
                chip.label.color = ft.Colors.WHITE if chip.selected else PRIMARY_BLUE

            if search_pending:
                show_result(screen, *list_controls)
                return

            candidates = documents
            if matching_ids is not None:
                candidates = [documents_by_id[document_id] for document_id in matching_ids if document_id in documents_by_id]

            visible = [
                document for document in candidates
                if selected_tag == "all" or any(
                    str(tag["id"]) == selected_tag for tag in document.get("tags") or []
                )
            ]
            rows = [
                ft.Container(
                    border=ft.Border(bottom=ft.BorderSide(1, "#dee2e6")),
                    content=ft.ListTile(
                        title=ft.Text(document["originalFileName"], weight=ft.FontWeight.W_500),
                        subtitle=ft.Column(
                            spacing=4,
                            controls=[ft.Text(uploaded_at(document)), document_tags(document)],
                        ),
                        trailing=ft.Icon(ft.Icons.CHEVRON_RIGHT),
                        data=document["id"],
                        on_click=show_details,
                    ),
                )
                for document in visible
            ]
            if rows:
                document_list = ft.Column(controls=rows, spacing=0)
            else:
                if matching_ids is not None:
                    message = "No matching documents found."
                elif not documents:
                    message = "No files uploaded yet."
                else:
                    message = "No documents with this tag."
                document_list = ft.Text(message)
            show_result(screen, *list_controls, document_list)

        async def on_search_input(_event) -> None:
            nonlocal matching_ids, search_pending, search_version
            query = (search_field.value or "").strip()
            search_version += 1
            version = search_version
            if len(query) < 3:
                matching_ids = None
                search_pending = False
                search_status.value = ""
                search_status.visible = False
                render_documents()
                return

            search_pending = True
            search_status.value = "Searching..."
            search_status.visible = True
            search_status.color = None
            render_documents()
            try:
                results = await search_documents(query)
            except (httpx.HTTPError, ValueError):
                if version == search_version:
                    matching_ids = None
                    search_pending = False
                    search_status.value = "Could not search documents."
                    search_status.color = ft.Colors.ERROR
                    render_documents()
                return

            if version == search_version:
                matching_ids = [result["documentId"] for result in results]
                search_pending = False
                search_status.value = ""
                search_status.visible = False
                render_documents()

        async def clear_search(_event) -> None:
            nonlocal selected_tag
            search_field.value = ""
            selected_tag = "all"
            await on_search_input(None)

        def filter_documents(event) -> None:
            nonlocal selected_tag
            selected_tag = event.control.data
            render_documents()

        search_field = ft.TextField(label="Search documents", on_change=on_search_input, expand=True)
        list_controls.extend(
            [ft.Row(controls=[search_field, ft.TextButton("Clear", on_click=clear_search)]), search_status],
        )

        try:
            tags = await get_json("/api/tags")
        except (httpx.HTTPError, ValueError):
            selected_tag = "all"
            list_controls.append(ft.Text("Could not load tags."))
        else:
            options = [("all", "All")]
            options.extend((str(tag["id"]), tag["name"]) for tag in tags)
            if selected_tag not in {tag_id for tag_id, _ in options}:
                selected_tag = "all"
            tag_filters = [
                ft.Chip(
                    label=ft.Text(label),
                    data=tag_id,
                    bgcolor=ft.Colors.WHITE,
                    selected_color=PRIMARY_BLUE,
                    show_checkmark=False,
                    border_side=ft.BorderSide(1, PRIMARY_BLUE),
                    on_select=filter_documents,
                )
                for tag_id, label in options
            ]
            list_controls.append(
                ft.Row(controls=[ft.Text("Filter:", weight=ft.FontWeight.W_500), *tag_filters], wrap=True, spacing=6)
            )
        render_documents()

    async def show_details(event) -> None:
        document_id = event.control.data
        upload_button.visible = False
        back = ft.TextButton("Back to list", on_click=show_documents)
        screen = show_loading(back)
        try:
            document = await get_json(f"/api/files/{document_id}")
        except (httpx.HTTPError, ValueError):
            show_result(screen, back, ft.Text("Could not load document details."))
            return

        filename = document["originalFileName"]
        extension = filename[-4:] if filename.lower().endswith(".pdf") else ".pdf"
        name = ft.TextField(
            label="New name",
            value=filename[:-4] if filename.lower().endswith(".pdf") else filename,
            suffix=ft.Text(extension),
        )
        status = ft.Text()

        async def save_change(method: str, action: str, payload: dict | None = None) -> None:
            if rename_button.disabled or body.content is not screen:
                return
            rename_button.disabled = delete_button.disabled = back.disabled = True
            status.value = ""
            page.update()

            try:
                await change_document(document_id, method, payload)
            except httpx.HTTPError as error:
                if method == "PATCH" and isinstance(error, httpx.HTTPStatusError) and error.response.status_code == 409:
                    status.value = "A document with that name already exists."
                else:
                    status.value = f"Could not {action} the document."
                status.color = ft.Colors.ERROR
                rename_button.disabled = delete_button.disabled = back.disabled = False
                page.update()
                return

            list_status.value = "Document renamed." if method == "PATCH" else "Document deleted."
            list_status.color = None
            list_status.visible = True
            await show_documents()

        async def rename_document(_event) -> None:
            new_name = (name.value or "").strip()
            if new_name.lower().endswith(".pdf"):
                new_name = new_name[:-4].rstrip()
            if not new_name:
                status.value = "Enter a file name."
                status.color = ft.Colors.ERROR
                page.update()
                return
            await save_change("PATCH", "rename", {"newFileName": new_name + extension})

        def confirm_delete(_event) -> None:
            async def delete_document(_event) -> None:
                page.pop_dialog()
                await save_change("DELETE", "delete")

            page.show_dialog(
                ft.AlertDialog(
                    modal=True,
                    title=ft.Text("Delete document?"),
                    content=ft.Text(filename),
                    actions=[
                        ft.TextButton("Cancel", on_click=lambda _event: page.pop_dialog()),
                        ft.TextButton("Delete", on_click=delete_document),
                    ],
                ),
            )

        rename_button = ft.FilledButton("Rename", on_click=rename_document)
        delete_button = ft.OutlinedButton(
            "Delete",
            on_click=confirm_delete,
            style=ft.ButtonStyle(color=ft.Colors.ERROR, side=ft.BorderSide(1, ft.Colors.ERROR)),
        )
        summary = (document.get("summary") or "").strip()
        show_result(
            screen,
            back,
            ft.Text(filename, size=24, weight=ft.FontWeight.BOLD),
            ft.Text(f"Uploaded at: {uploaded_at(document)}"),
            tag_editor(page, document),
            name,
            ft.Row(controls=[rename_button, delete_button], wrap=True),
            status,
            ft.Container(
                padding=12,
                bgcolor="#f5f7fa",
                border=ft.Border(left=ft.BorderSide(4, PRIMARY_BLUE)),
                border_radius=8,
                content=ft.Column(controls=[
                    ft.Text("Summary", size=18, weight=ft.FontWeight.BOLD),
                    ft.Text(summary or "No summary available yet.", selectable=True),
                ]),
            ),
        )

    async def on_pdf_selected(event: ft.FilePickerResultEvent) -> None:
        nonlocal selected_tag
        if not event.files or upload_button.disabled:
            return

        selected = event.files[0]
        if not selected.name.lower().endswith(".pdf") or not selected.bytes:
            list_status.value = "Select a non-empty PDF."
            list_status.color = ft.Colors.ERROR
            list_status.visible = True
            page.update()
            return

        screen = body.content
        upload_button.disabled = True
        list_status.value = "Uploading PDF..."
        list_status.color = None
        list_status.visible = True
        page.update()

        try:
            await upload_pdf(selected.name, selected.bytes)
        except httpx.HTTPError:
            list_status.value = "Could not upload the PDF."
            list_status.color = ft.Colors.ERROR
            upload_button.disabled = False
            page.update()
            return

        list_status.value = "PDF uploaded successfully."
        list_status.color = NAV_GREEN
        selected_tag = "all"
        upload_button.disabled = False
        if body.content is screen:
            await show_documents()
        else:
            page.update()

    picker = ft.FilePicker(on_result=on_pdf_selected)
    page.services.append(picker)
    upload_button = ft.Button(
        "Upload Document",
        bgcolor=ft.Colors.WHITE,
        color=NAV_GREEN,
        style=ft.ButtonStyle(shape=ft.RoundedRectangleBorder(radius=6)),
        action=ft.PickFiles(
            picker,
            file_type=ft.FilePickerFileType.CUSTOM,
            allowed_extensions=["pdf"],
            with_data=True,
        ),
    )
    page.appbar = ft.AppBar(
        leading=ft.Icon(ft.Icons.DESCRIPTION_OUTLINED, size=20),
        leading_width=40,
        center_title=False,
        title_spacing=0,
        title=ft.Row(controls=[
            ft.TextButton(
                "Documents",
                on_click=show_documents,
                style=ft.ButtonStyle(color=ft.Colors.WHITE),
            ),
            upload_button,
        ]),
        bgcolor=NAV_GREEN,
        color=ft.Colors.WHITE,
    )

    await show_documents()


if __name__ == "__main__":
    ft.run(main)
